# Распознавание штрихов через Windows RecognizerContext (Microsoft.Ink)
param(
    [Parameter(Mandatory = $true)][string]$InkFile,
    [Parameter(Mandatory = $true)][string]$OutFile
)
$ErrorActionPreference = "Stop"

Add-Type -Path "C:\Program Files\Common Files\Microsoft Shared\INK\Microsoft.Ink.dll"

$strokesJson = Get-Content $InkFile -Raw | ConvertFrom-Json

$ink = New-Object Microsoft.Ink.Ink

# штрихи создаются в порядке следования; id присваиваются по порядку
$strokeIds = @()
foreach ($s in $strokesJson) {
    $n = $s.pts.Count
    $arr = New-Object 'System.Int32[]' (2 * $n)
    for ($k = 0; $k -lt $n; $k++) {
        $arr[2 * $k] = [int]$s.pts[$k][0]
        $arr[2 * $k + 1] = [int]$s.pts[$k][1]
    }
    $stroke = $ink.CreateStroke($arr)
    $strokeIds += $stroke.Id
}

# общее распознавание всех штрихов сразу
$rc = New-Object Microsoft.Ink.RecognizerContext
$rc.Strokes = $ink.Strokes
$mode = [Microsoft.Ink.RecognitionModes]0
$result = $rc.Recognize([ref]$mode)
Write-Output ("FULL=" + $result.TopAlternate.ToString())
$lines = @()
$lines += ("FULL=" + $result.TopAlternate.ToString())

# распознавание каждого штриха отдельно (свой Ink на штрих)
$i = 0
foreach ($s in $strokesJson) {
    $n = $s.pts.Count
    $one = New-Object Microsoft.Ink.Ink
    $arr = New-Object 'System.Int32[]' (2 * $n)
    for ($k = 0; $k -lt $n; $k++) {
        $arr[2 * $k] = [int]$s.pts[$k][0]
        $arr[2 * $k + 1] = [int]$s.pts[$k][1]
    }
    $null = $one.CreateStroke($arr)
    $rc2 = New-Object Microsoft.Ink.RecognizerContext
    $rc2.Strokes = $one.Strokes
    $m2 = [Microsoft.Ink.RecognitionModes]0
    $r2 = $rc2.Recognize([ref]$m2)
    $lines += ("STROKE " + $i + " " + $r2.TopAlternate.ToString())
    $i++
}
[System.IO.File]::WriteAllLines($OutFile, $lines)
