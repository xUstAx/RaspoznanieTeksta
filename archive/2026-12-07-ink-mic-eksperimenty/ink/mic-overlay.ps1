# MIC-OVERLAY: vidimaya panelya matematicheskogo vvoda na holste prilozheniya.
# Parametry: x y w h (ehkrannye koordinaty oblasti holsta) + put' k fajlu rezul'tata.
# Pol'zovatel' risuet v paneli i zhmet "Vstatit'" -> MathML pishetsya v fajl.
param(
    [int]$x = 200,
    [int]$y = 150,
    [int]$w = 900,
    [int]$h = 600,
    [string]$outFile = "C:\Users\user\Desktop\UNIVER\GIT\RaspoznanieTeksta-Word\ink\mic-mathml.txt",
    [string]$logFile = "C:\Users\user\Desktop\UNIVER\GIT\RaspoznanieTeksta-Word\ink\mic-overlay.log"
)
$ErrorActionPreference = 'Continue'

Add-Type -AssemblyName System.Windows.Forms

Add-Type -TypeDefinition @"
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;
using System.Text;

[ComVisible(true)]
[Guid("683336B5-A47D-4358-96F9-875A472AE70A")]
[InterfaceType(ComInterfaceType.InterfaceIsIDispatch)]
public interface IMicEventsH {
    [DispId(0)] void Insert([MarshalAs(UnmanagedType.BStr)] string mathMl);
    [DispId(1)] void Close();
    [DispId(2)] void Paint(long hdc, int left, int top, int right, int bottom, int element, int state);
    [DispId(3)] void Clear();
}

[ComVisible(true)]
public class MicEventSinkH : IMicEventsH {
    public void Insert(string mathMl) {
        MicHelperH.InsertFired = true;
        if (mathMl != null && mathMl.Length > 0) {
            MicHelperH.MathMl = mathMl;
        } else {
            MicHelperH.LastError = "Insert s pustoj strokoj";
        }
    }
    public void Close() { MicHelperH.Closed = true; }

    // hdc — LONG_PTR (64 bit!) — inache dispatch provalivaetsya
    public void Paint(long hdc, int left, int top, int right, int bottom, int element, int state) {
        MicHelperH.PaintLog.Add("Paint hdc=" + hdc + " rect=" + left + "," + top + "," + right + "," + bottom +
            " element=" + element + " state=" + state);
        if (hdc == 0) return;
        MicEventSinkH.RECT r;
        r.left = left; r.top = top; r.right = right; r.bottom = bottom;
        IntPtr br = CreateSolidBrush(0x00FFFFFF);
        FillRect((IntPtr)hdc, ref r, br);
        DeleteObject(br);
    }
    public void Clear() { MicHelperH.PaintLog.Add("EVENT Clear"); }

    [StructLayout(LayoutKind.Sequential)]
    public struct RECT { public int left, top, right, bottom; }
    [DllImport("gdi32.dll")] private static extern IntPtr CreateSolidBrush(uint color);
    [DllImport("gdi32.dll")] private static extern bool DeleteObject(IntPtr obj);
    [DllImport("user32.dll")] private static extern int FillRect(IntPtr hdc, ref MicEventSinkH.RECT lprc, IntPtr hbr);
}

[ComVisible(false)]
[ComImport, Guid("EBA615AA-FAC6-4738-BA5F-FF09E9FE473E"), InterfaceType(ComInterfaceType.InterfaceIsDual)]
public interface IMathInputControlH {
    void Show();
    void Hide();
    void IsVisible([Out, MarshalAs(UnmanagedType.VariantBool)] out bool shown);
    void GetPosition(out int left, out int top, out int right, out int bottom);
    void SetPosition(int left, int top, int right, int bottom);
    void Clear();
    void SetCustomPaint(int element, [MarshalAs(UnmanagedType.VariantBool)] bool paint);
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

public static class MicHelperH {
    public static bool InsertFired = false;
    public static bool Closed = false;
    public static string MathMl = null;
    public static string LastError = "";
    public static IntPtr PanelHwnd = IntPtr.Zero;
    public static System.Collections.Generic.List<string> PaintLog =
        new System.Collections.Generic.List<string>();

    private delegate bool EnumProc(IntPtr h, IntPtr l);
    [DllImport("user32.dll")] private static extern bool EnumWindows(EnumProc cb, IntPtr l);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern int GetClassName(IntPtr h, StringBuilder sb, int n);
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
    [DllImport("user32.dll")] private static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int w, int ht, uint flags);
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int left, top, right, bottom; }
    [DllImport("user32.dll")] private static extern bool GetWindowRect(IntPtr h, out RECT rc);
    [DllImport("user32.dll")] private static extern bool MoveWindow(IntPtr h, int x, int y, int w, int ht, bool repaint);
    [DllImport("user32.dll")] private static extern int GetSystemMetrics(int index);

    // najti okno paneli i sdelat' ego poverh vsego (topmost)
    public static void MakeTopmost() {
        EnumWindows((h, l) => {
            uint pid;
            GetWindowThreadProcessId(h, out pid);
            if (pid == (uint)System.Diagnostics.Process.GetCurrentProcess().Id) {
                var sb = new System.Text.StringBuilder(256);
                GetClassName(h, sb, 256);
                if (sb.ToString() == "MathInputControl_Window") {
                    PanelHwnd = h;
                    // HWND_TOPMOST(-1), SWP_NOMOVE|SWP_NOSIZE(0x3)
                    SetWindowPos(h, (IntPtr)(-1), 0, 0, 0, 0, 0x3);
                }
            }
            return true;
        }, IntPtr.Zero);
    }

    // vsya rabota s COM vnutri C#: sozdanie + advise + pokaz + perenos ramki s knopkami na ehkran
    public static object CreateAdviseShow(string caption, int x, int y, out string log) {
        var lg = new List<string>();
        Type t = Type.GetTypeFromProgID("micaut.MathInputControl.1");
        object mic = Activator.CreateInstance(t);
        lg.Add("MIC sozdan");

        // advise sinka sobytij
        try {
            var cpc = (IConnectionPointContainer)mic;
            IConnectionPoint cp;
            cpc.FindConnectionPoint(new Guid("683336B5-A47D-4358-96F9-875A472AE70A"), out cp);
            int cookie;
            cp.Advise(new MicEventSinkH(), out cookie);
            lg.Add("Advise OK");
        } catch (Exception ex) { lg.Add("Advise FAIL: " + ex.Message); }

        IMathInputControlH c = (IMathInputControlH)mic;
        try { c.SetCaptionText(caption); lg.Add("zagolovok zadan"); }
        catch (Exception ex) { lg.Add("zagolovok FAIL: " + ex.Message); }
        // chisto belyj fon oblasti pis'ma (256) i paneli rezul'tata (512)
        try { c.SetCustomPaint(256, true); c.SetCustomPaint(512, true); lg.Add("SetCustomPaint OK (belyj fon)"); }
        catch (Exception ex) { lg.Add("SetCustomPaint FAIL: " + ex.Message); }
        // BEZ SetPosition: panel celikom (ramka s knopkami + oblast pis'ma) stavit sebya sama
        try { c.Show(); lg.Add("Show OK"); }
        catch (Exception ex) { lg.Add("Show FAIL: " + ex.Message); }

        System.Threading.Thread.Sleep(1500);
        // ramka (MathInput_Window) perenositsya na (x,y) bez izmeneniya razmera;
        // esli ne vhodit v ehkran — podzhat' vnutr granic
        int sw = GetSystemMetrics(0);   // SM_CXSCREEN
        int sh = GetSystemMetrics(1);   // SM_CYSCREEN
        bool frameMoved = false;
        EnumWindows((h, l) => {
            uint pid;
            GetWindowThreadProcessId(h, out pid);
            if (pid == (uint)System.Diagnostics.Process.GetCurrentProcess().Id) {
                var sb = new StringBuilder(256);
                GetClassName(h, sb, 256);
                string cls = sb.ToString();
                if (cls == "MathInput_Window" || cls == "MathInputControl_Window") {
                    RECT rc; GetWindowRect(h, out rc);
                    int w0 = rc.right - rc.left, h0 = rc.bottom - rc.top;
                    lg.Add("okno do: " + cls + " " + rc.left + "," + rc.top + " " + w0 + "x" + h0);
                    if (cls == "MathInput_Window") {
                        int nx = x, ny = y;
                        if (nx + w0 > sw) nx = Math.Max(0, sw - w0 - 8);
                        if (ny + h0 > sh) ny = Math.Max(0, sh - h0 - 8);
                        MoveWindow(h, nx, ny, w0, h0, true);
                        frameMoved = true;
                        lg.Add("ramka perenesena v " + nx + "," + ny);
                    }
                }
            }
            return true;
        }, IntPtr.Zero);
        lg.Add("ramka naidena: " + frameMoved);

        System.Threading.Thread.Sleep(300);
        MakeTopmostAll();
        lg.Add("topmost hwnd=" + PanelHwnd);
        log = string.Join(Environment.NewLine, lg.ToArray());
        return mic;
    }

    // oba okna paneli — poverh vsego
    public static void MakeTopmostAll() {
        EnumWindows((h, l) => {
            uint pid;
            GetWindowThreadProcessId(h, out pid);
            if (pid == (uint)System.Diagnostics.Process.GetCurrentProcess().Id) {
                var sb = new StringBuilder(256);
                GetClassName(h, sb, 256);
                if (sb.ToString() == "MathInput_Window" || sb.ToString() == "MathInputControl_Window") {
                    PanelHwnd = h;
                    SetWindowPos(h, (IntPtr)(-1), 0, 0, 0, 0, 0x3);
                }
            }
            return true;
        }, IntPtr.Zero);
    }

    public static void HidePanel(object micCom) {
        try { ((IMathInputControlH)micCom).Hide(); } catch { }
    }
}
"@

$log = New-Object System.Collections.Generic.List[string]
function Log($m) { $log.Add($m) }

try {
    $cap = "Распознавание формулы — нарисуйте и нажмите «Вставить»"
    $log1 = ""
    $mic = [MicHelperH]::CreateAdviseShow($cap, $x, $y, [ref]$log1)
    $log1 -split "`n" | ForEach-Object { Log $_ }

    # TSIKL SOOBSHCHENIJ: zhdem Insert ili zakrytiya paneli
    Log "ozhidanie knopki 'Vstavit'..."
    while (-not [MicHelperH]::InsertFired -and -not [MicHelperH]::Closed) {
        [System.Windows.Forms.Application]::DoEvents()
        Start-Sleep -Milliseconds 50
    }

    if ([MicHelperH]::InsertFired) {
        Log "EVENT Insert"
        if ([MicHelperH]::MathMl) {
            [IO.File]::WriteAllText($outFile, [MicHelperH]::MathMl, (New-Object System.Text.UTF8Encoding $false))
            Log "MathML zapisan ($(([MicHelperH]::MathMl.Length)) simv.)"
        } else {
            [IO.File]::WriteAllText($outFile, "", (New-Object System.Text.UTF8Encoding $false))
            Log "Insert bez MathML; err=$([MicHelperH]::LastError)"
        }
    } else {
        Log "panel zakryta bez vstavki"
    }

    # zhurnal vyzovov Paint (diagnostika belyh fonov)
    foreach ($p in [MicHelperH]::PaintLog) { Log $p }
    Log "vsego Paint-vyzovov: $([MicHelperH]::PaintLog.Count)"

    try { [MicHelperH]::HidePanel($mic) } catch {}
} catch {
    Log "FATAL: $($_.Exception.Message)"
}

[IO.File]::WriteAllLines($logFile, $log, (New-Object System.Text.UTF8Encoding $false))
