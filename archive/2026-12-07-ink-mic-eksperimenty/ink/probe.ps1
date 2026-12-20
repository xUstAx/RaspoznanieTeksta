# Проба: Windows Ink Analyzer на штрихах нашего холста
param([switch]$Probe)

Add-Type -Path "C:\Program Files\Common Files\Microsoft Shared\INK\Microsoft.Ink.dll"

$ink = New-Object Microsoft.Ink.Ink
$analyzer = $null

# штрихи: «1» (флажок+стойка), дробная черта, «x» (две диагонали)
$strokeData = @(
    @{ id = 1; pts = @( @("126,152"), @("132,158"), @(132, 160), @(132, 165), @(132, 200) ) }
)

function AddTestStrokes {
    # числитель «1» с флажком
    $pts = New-Object 'Microsoft.Ink.Point[]' 3
    $pts[0] = New-Object Microsoft.Ink.Point (126, 152)
    $pts[1] = New-Object Microsoft.Ink.Point (132, 158)
    $pts[2] = New-Object Microsoft.Ink.Point (132, 200)
    $s1 = $ink.CreateStroke($pts)
    Write-Output ("stroke1 id=" + $s1.Id)
    # дробная черта
    $pts2 = New-Object 'Microsoft.Ink.Point[]' 2
    $pts2[0] = New-Object Microsoft.Ink.Point (105, 205)
    $pts2[1] = New-Object Microsoft.Ink.Point (135, 205)
    $s2 = $ink.CreateStroke($pts2)
    Write-Output ("stroke2 id=" + $s2.Id)
    # «x» левая диагональ
    $pts3 = New-Object 'Microsoft.Ink.Point[]' 2
    $pts3[0] = New-Object Microsoft.Ink.Point (120, 215)
    $pts3[1] = New-Object Microsoft.Ink.Point (145, 250)
    $s3 = $ink.CreateStroke($pts3)
    Write-Output ("stroke3 id=" + $s3.Id)
    # «x» правая диагональ
    $pts4 = New-Object 'Microsoft.Ink.Point[]' 2
    $pts4[0] = New-Object Microsoft.Ink.Point (145, 215)
    $pts4[1] = New-Object Microsoft.Ink.Point (120, 250)
    $s4 = $ink.CreateStroke($pts4)
    Write-Output ("stroke4 id=" + $s4.Id)
}
AddTestStrokes

$analyzer = New-Object Microsoft.Ink.InkAnalyzer($ink, $null)
Write-Output ("analyzer created: " + ($analyzer -ne $null))

$status = $analyzer.Analyze()
Write-Output ("analysis ok: " + $status.Successful)

$root = $analyzer.RootNode
function Walk($n, $depth) {
    $pad = "  " * $depth
    $str = ""
    try { $str = $n.GetRecognizedString() } catch { $str = "(no str)" }
    Write-Output ($pad + $n.GetType().Name + " str='" + $str + "'")
    foreach ($c in $n.SubNodes) { Walk $c ($depth + 1) }
}
Walk $root 0
