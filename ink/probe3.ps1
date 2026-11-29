# Probe 2: RecognizerContext on our strokes (ASCII only)
$inkDll = "C:\Program Files\Common Files\Microsoft Shared\INK\Microsoft.Ink.dll"

Write-Output "=== DLLs in INK folder:"
Get-ChildItem "C:\Program Files\Common Files\Microsoft Shared\INK" -Filter *.dll |
    ForEach-Object { Write-Output ("  " + $_.Name) }

$analysisDll = "C:\Program Files\Common Files\Microsoft Shared\INK\Microsoft.Ink.Analysis.dll"
Write-Output ("Microsoft.Ink.Analysis.dll exists: " + (Test-Path $analysisDll))

Add-Type -Path $inkDll
Add-Type -AssemblyName System.Drawing

$ink = New-Object Microsoft.Ink.Ink

function AddPolyline($coords, $name) {
    $s = $ink.CreateStroke([int[]]$coords)
    Write-Output ("  stroke '" + $name + "' id=" + $s.Id)
}

# "1" with flag
AddPolyline @(126,152, 132,158, 132,200) "1"
# fraction bar
AddPolyline @(105,205, 135,205) "bar"
# "x" two diagonals
AddPolyline @(120,215, 145,250) "x-a"
AddPolyline @(145,215, 120,250) "x-b"

Write-Output "=== recognizers:"
$recognizers = New-Object Microsoft.Ink.Recognizers
foreach ($r in $recognizers) {
    Write-Output ("  " + $r.Name + " | languages: " + ($r.Languages -join ","))
}

Write-Output "=== RecognitionModes:"
[Enum]::GetNames([Microsoft.Ink.RecognitionModes]) | ForEach-Object { Write-Output ("  " + $_) }

Write-Output "=== RecognizerContext: vse shtRihi odnovremenno:"
$rc = New-Object Microsoft.Ink.RecognizerContext
$rc.Strokes = $ink.Strokes
$mode = [Microsoft.Ink.RecognitionModes]0
$result = $rc.Recognize([ref]$mode)
$alt = $result.TopAlternate
Write-Output ("  vse: '" + $alt.ToString() + "' (conf=" + $alt.Confidence + ")")

Write-Output "=== RecognizerContext per stroke (otdel'nyy Ink na kazhdyy):"
foreach ($s in $ink.Strokes) {
    $one = New-Object Microsoft.Ink.Ink
    $one.CreateStroke($s.GetPoints())
    $rc2 = New-Object Microsoft.Ink.RecognizerContext
    $rc2.Strokes = $one.Strokes
    $mode2 = [Microsoft.Ink.RecognitionModes]0
$r2 = $rc2.Recognize([ref]$mode2)
    $top = $r2.TopAlternate.ToString()
    Write-Output ("  stroke id=" + $s.Id + " -> '" + $top + "'")
}
