# PROBE UIA-MIC: gde knopka "Vstatit'" — obhod okon MathInput cherez UIA (tol'ko chtenie)
$ErrorActionPreference = 'Continue'
Add-Type -AssemblyName UIAutomationClient
Add-Type -AssemblyName UIAutomationTypes

Add-Type -TypeDefinition @"
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text;

public static class MicWin {
    public static List<IntPtr> Hwnds = new List<IntPtr>();
    public static List<string> Names = new List<string>();

    private delegate bool EnumProc(IntPtr h, IntPtr l);
    [DllImport("user32.dll")] private static extern bool EnumWindows(EnumProc cb, IntPtr l);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetClassName(IntPtr h, StringBuilder sb, int n);
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] private static extern bool IsWindowVisible(IntPtr h);

    public static void Collect() {
        Hwnds.Clear(); Names.Clear();
        EnumWindows((h, l) => {
            uint pid;
            GetWindowThreadProcessId(h, out pid);
            if (pid == (uint)System.Diagnostics.Process.GetCurrentProcess().Id && IsWindowVisible(h)) {
                var sb = new StringBuilder(256);
                GetClassName(h, sb, 256);
                string cls = sb.ToString();
                if (cls.StartsWith("MathInput")) { Hwnds.Add(h); Names.Add(cls); }
            }
            return true;
        }, IntPtr.Zero);
    }
}
"@

$out = New-Object System.Collections.Generic.List[string]

$mic = New-Object -ComObject "micaut.MathInputControl.1"
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;

[ComVisible(false)]
[ComImport, Guid("EBA615AA-FAC6-4738-BA5F-FF09E9FE473E"), InterfaceType(ComInterfaceType.InterfaceIsDual)]
public interface IMathInputControlU {
    void Show();
    void Hide();
    void IsVisible([Out, MarshalAs(UnmanagedType.VariantBool)] out bool shown);
    void GetPosition(out int left, out int top, out int right, out int bottom);
    void SetPosition(int left, int top, int right, int bottom);
    void Clear();
    void SetCustomPaint(int element, [MarshalAs(UnmanagedType.IUnknown)] object paint);
    void SetCaptionText([MarshalAs(UnmanagedType.LPWStr)] string text);
    void LoadInk([MarshalAs(UnmanagedType.Interface)] object ink);
    void SetOwnerWindow([MarshalAs(UnmanagedType.IUnknown)] object window);
    void EnableExtendedButtons([MarshalAs(UnmanagedType.VariantBool)] bool extended);
    void GetPreviewHeight(out int height);
    void SetPreviewHeight(int height);
    void EnableAutoGrow([MarshalAs(UnmanagedType.VariantBool)] bool autoGrow);
    void AddFunctionName([MarshalAs(UnmanagedType.LPWStr)] string name);
    void RemoveFunctionName([MarshalAs(UnmanagedType.LPWStr)] string name);
    void GetHoverIcon([Out, MarshalAs(UnmanagedType.IUnknown)] out object image);
}
"@
$c = [IMathInputControlU]$mic
$c.Show()
Start-Sleep -Milliseconds 2000
[MicWin]::Collect()

$walker = [System.Windows.Automation.TreeWalker]::ControlViewWalker
for ($i = 0; $i -lt [MicWin]::Hwnds.Count; $i++) {
    $h = [MicWin]::Hwnds[$i]
    $cls = [MicWin]::Names[$i]
    $out.Add("=== okno $cls hwnd=$h ===")
    try {
        $el = [System.Windows.Automation.AutomationElement]::FromHandle($h)
        $r = $el.Current.BoundingRectangle
        $out.Add("root: name='$($el.Current.Name)' class='$($el.Current.ClassName)' rect=$($r.X),$($r.Y) $($r.Width)x$($r.Height)")
        $all = $el.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition)
        $out.Add("potomkov: $($all.Count)")
        foreach ($ch in $all) {
            $cr = $ch.Current.BoundingRectangle
            $out.Add("  [$($ch.Current.ControlType.ProgrammaticName)] name='$($ch.Current.Name)' rect=$([int]$cr.X),$([int]$cr.Y) $([int]$cr.Width)x$([int]$cr.Height)")
        }
    } catch {
        $out.Add("UIA FAIL: $($_.Exception.Message)")
    }
}

try { $c.Hide() } catch {}

[IO.File]::WriteAllLines("C:\Users\user\Desktop\UNIVER\GIT\RaspoznanieTeksta-Word\ink\mic-uia-tree.txt", $out, (New-Object System.Text.UTF8Encoding $false))
