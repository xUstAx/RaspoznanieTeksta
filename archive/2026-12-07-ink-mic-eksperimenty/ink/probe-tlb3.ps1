# PROBE TLB3: vse tipy micaut.dll + metody interfeisov kraski (custom paint)
$ErrorActionPreference = 'Stop'

Add-Type -TypeDefinition @"
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;
using System.Text;

public static class TlbDump3 {
    [DllImport("oleaut32.dll", CharSet = CharSet.Unicode)]
    private static extern int LoadTypeLibEx(string name, int regKind, out ITypeLib tlb);

    public static List<string> Run(string path) {
        ITypeLib tlb;
        int hr = LoadTypeLibEx(path, 2, out tlb);
        if (hr != 0) throw new Exception("hr=0x" + hr.ToString("X"));
        var res = new List<string>();
        int count = tlb.GetTypeInfoCount();
        for (int i = 0; i < count; i++) {
            string tname, tdoc, hf; int hc;
            tlb.GetDocumentation(i, out tname, out tdoc, out hc, out hf);
            ITypeInfo ti;
            tlb.GetTypeInfo(i, out ti);
            IntPtr pAttr;
            ti.GetTypeAttr(out pAttr);
            var attr = (System.Runtime.InteropServices.ComTypes.TYPEATTR)Marshal.PtrToStructure(
                pAttr, typeof(System.Runtime.InteropServices.ComTypes.TYPEATTR));
            res.Add("[" + i + "] " + tname + " guid=" + attr.guid + " kind=" + attr.typekind + " funcs=" + attr.cFuncs);
            // dlya interfeisov s 'Paint' v imeni — polnyi spisok metodov
            if (tname.Contains("Paint") || tname.Contains("Render") || tname.Contains("Color")) {
                for (short f = 0; f < attr.cFuncs; f++) {
                    IntPtr pFunc;
                    ti.GetFuncDesc(f, out pFunc);
                    var fd = (System.Runtime.InteropServices.ComTypes.FUNCDESC)Marshal.PtrToStructure(
                        pFunc, typeof(System.Runtime.InteropServices.ComTypes.FUNCDESC));
                    string[] names = new string[fd.cParams + 1];
                    int pc;
                    ti.GetNames(fd.memid, names, names.Length, out pc);
                    string sig = "  " + names[0] + "(";
                    for (int p = 1; p < pc; p++) sig += (p > 1 ? ", " : "") + names[p];
                    sig += ") inv=" + fd.invkind;
                    res.Add(sig);
                    ti.ReleaseFuncDesc(pFunc);
                }
            }
            ti.ReleaseTypeAttr(pAttr);
        }
        return res;
    }
}
"@

[TlbDump3]::Run("C:\Program Files\Common Files\Microsoft Shared\INK\micaut.dll") | ForEach-Object { $_ }
