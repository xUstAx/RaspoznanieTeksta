param([string]$Path, [string]$Report)
# Updates the table of contents and fields of the .docx with a fresh hidden Word instance,
# saves it in place and writes statistics to $Report (UTF-8, TSV):
#   pages / tocs / paragraphs / tables / inline-shapes / word-version  — key<TAB>value
#   T<TAB>text        — line of the built table of contents (title TAB page number)
#   P<TAB>n<TAB>page<TAB>style<TAB>text — first 80 paragraphs of the document (title page, contents)
# ASCII only on purpose: PowerShell 5.1 reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'
$lines = New-Object System.Collections.Generic.List[string]
$word = New-Object -ComObject Word.Application
if ($word.Documents.Count -gt 0) {
    # attached to someone's running Word instance: do not touch it
    Write-Output 'SKIP: Word instance already has open documents'
    [void][System.Runtime.InteropServices.Marshal]::ReleaseComObject($word)
    exit 2
}
$word.Visible = $false
$word.DisplayAlerts = 0
try {
    $doc = $word.Documents.Open($Path, $false, $false)
    $count = $doc.TablesOfContents.Count
    for ($i = 1; $i -le $count; $i++) { [void]$doc.TablesOfContents.Item($i).Update() }
    [void]$doc.Fields.Update()
    $doc.Save()
    $lines.Add("pages`t" + $doc.ComputeStatistics(2))
    $lines.Add("tocs`t" + $count)
    if ($count -gt 0) {
        $toc = $doc.TablesOfContents.Item(1)
        foreach ($p in $toc.Range.Paragraphs) {
            $t = $p.Range.Text.Replace("`r", "").Replace("`n", "")
            $lines.Add("T`t" + $t)
        }
    }
    # the first 80 paragraphs cover the title page and the contents; item access by index is
    # slow for large numbers, the rest of the document is not walked here
    $n = [Math]::Min(80, $doc.Paragraphs.Count)
    for ($i = 1; $i -le $n; $i++) {
        $p = $doc.Paragraphs.Item($i)
        $t = $p.Range.Text.Replace("`r", " ").Replace("`n", " ").Trim()
        if ($t.Length -gt 0) {
            $lines.Add("P`t" + $i + "`t" + $p.Range.Information(3) + "`t" + $p.Range.Style.NameEnglish + "`t" + $t)
        }
    }
    $lines.Add("paragraphs`t" + $doc.Paragraphs.Count)
    $lines.Add("tables`t" + $doc.Tables.Count)
    $lines.Add("inline-shapes`t" + $doc.InlineShapes.Count)
    $lines.Add("word-version`t" + $word.Version)
    $doc.Close(0)
} finally {
    if ($word.Documents.Count -eq 0) { $word.Quit() }
    [void][System.Runtime.InteropServices.Marshal]::ReleaseComObject($word)
}
[System.IO.File]::WriteAllLines($Report, $lines, (New-Object System.Text.UTF8Encoding($false)))
Write-Output "done"
