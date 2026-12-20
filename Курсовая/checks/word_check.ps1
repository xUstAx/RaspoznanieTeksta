param([string]$Dir, [string]$Out)
# Opens every formula-*.html in $Dir with a fresh hidden Word instance (COM) and
# writes one tab-separated line per file: file, OMaths count, paragraphs, function types, text.
# ASCII only on purpose: PowerShell 5.1 reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'
$files = Get-ChildItem -LiteralPath $Dir -Filter 'formula-*.html' | Sort-Object Name
$lines = New-Object System.Collections.Generic.List[string]
$lines.Add("file`tomaths`tparagraphs`tfunctions`ttext")
$word = New-Object -ComObject Word.Application
if ($word.Documents.Count -gt 0) {
    # attached to someone's running Word instance: do not touch it
    Write-Output "SKIP: Word instance already has open documents"
    [void][System.Runtime.InteropServices.Marshal]::ReleaseComObject($word)
    exit 2
}
$word.Visible = $false
$word.DisplayAlerts = 0
try {
    $typeNames = @{}
    try {
        $t = [Microsoft.Office.Interop.Word.WdOMathFunctionType]
        foreach ($n in [enum]::GetNames($t)) { $typeNames[[int][enum]::Parse($t, $n)] = $n }
    } catch { $typeNames = @{} }
    foreach ($f in $files) {
        $doc = $word.Documents.Open($f.FullName, $false, $true)
        try {
            $n = $doc.OMaths.Count
            $pc = $doc.Paragraphs.Count
            $funcs = New-Object System.Collections.Generic.List[string]
            $text = ''
            for ($i = 1; $i -le $n; $i++) {
                $om = $doc.OMaths.Item($i)
                for ($j = 1; $j -le $om.Functions.Count; $j++) {
                    $ty = [int]$om.Functions.Item($j).Type
                    if ($typeNames.ContainsKey($ty)) { $funcs.Add($typeNames[$ty]) } else { $funcs.Add([string]$ty) }
                }
                if ($text -ne '') { $text += ' || ' }
                $text += $om.Range.Text
            }
            $lines.Add($f.Name + "`t" + $n + "`t" + $pc + "`t" + ($funcs -join '+') + "`t" + $text)
        } finally {
            $doc.Close(0)
        }
    }
} finally {
    if ($word.Documents.Count -eq 0) { $word.Quit() }
    [void][System.Runtime.InteropServices.Marshal]::ReleaseComObject($word)
}
[System.IO.File]::WriteAllLines($Out, $lines, (New-Object System.Text.UTF8Encoding($false)))
Write-Output ("checked " + $files.Count)
