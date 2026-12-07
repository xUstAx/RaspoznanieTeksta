# PROBE EVT: tochnye tipy parametrov sobytij _IMathInputControlEvents (vt)
$ErrorActionPreference = 'Stop'

Add-Type -TypeDefinition @"
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;

public static class EvtDump {
    [DllImport("oleaut32.dll", CharSet = CharSet.Unicode)]
    private static extern int LoadTypeLibEx(string name, int regKind, out ITypeLib tlb);

    public static List<string> Run(string path, int typeIndex) {
        ITypeLib tlb;
        int hr = LoadTypeLibEx(path, 2, out tlb);
        if (hr != 0) throw new Exception("hr=0x" + hr.ToString("X"));
        var res = new List<string>();
        ITypeInfo ti;
        tlb.GetTypeInfo(typeIndex, out ti);
        string tname, tdoc, hf; int hc;
        tlb.GetDocumentation(typeIndex, out tname, out tdoc, out hc, out hf);
        res.Add("tip: " + tname);
        IntPtr pAttr;
        ti.GetTypeAttr(out pAttr);
        var attr = (System.Runtime.InteropServices.ComTypes.TYPEATTR)Marshal.PtrToStructure(
            pAttr, typeof(System.Runtime.InteropServices.ComTypes.TYPEATTR));
        for (short f = 0; f < attr.cFuncs; f++) {
            IntPtr pFunc;
            ti.GetFuncDesc(f, out pFunc);
            var fd = (System.Runtime.InteropServices.ComTypes.FUNCDESC)Marshal.PtrToStructure(
                pFunc, typeof(System.Runtime.InteropServices.ComTypes.FUNCDESC));
            string[] names = new string[fd.cParams + 1];
            int pc;
            ti.GetNames(fd.memid, names, names.Length, out pc);
            string sig = names[0] + " memid=" + fd.memid + " inv=" + fd.invkind + " (";
            for (int p = 0; p < fd.cParams; p++) {
                IntPtr elem = new IntPtr(fd.lprgelemdescParam.ToInt64() + p * 32);
                short vt = 0;
                try { vt = Marshal.ReadInt16(elem, 8); } catch { }
                IntPtr lpValue = IntPtr.Zero;
                try { lpValue = Marshal.ReadIntPtr(elem); } catch { }
                string extra = "";
                if ((vt == 26 || vt == 29) && lpValue != IntPtr.Zero) {
                    try {
                        short vt2 = Marshal.ReadInt16(lpValue, 8);
                        extra = "->" + vt2;
                    } catch { }
                }
                sig += (p > 0 ? ", " : "") + "vt=" + vt + extra;
                // poetapnaya zapis': esli padenie — chast' sohranitsya
                res.Add(sig);
            }
            sig += ")";
            res.Add(sig);
            ti.ReleaseFuncDesc(pFunc);
        }
        ti.ReleaseTypeAttr(pAttr);
        return res;
    }
}
"@

$out = New-Object System.Collections.Generic.List[string]
[IO.File]::WriteAllText("C:\Users\user\Desktop\UNIVER\GIT\RaspoznanieTeksta-Word\ink\mic-evt.txt", "start`r`n")
try {
    [EvtDump]::Run("C:\Program Files\Common Files\Microsoft Shared\INK\micaut.dll", 0) | ForEach-Object { $out.Add($_) }
} catch {
    $out.Add("FATAL: " + $_.Exception.Message)
}
[IO.File]::WriteAllLines("C:\Users\user\Desktop\UNIVER\GIT\RaspoznanieTeksta-Word\ink\mic-evt.txt", $out, (New-Object System.Text.UTF8Encoding $false))
