# Распознавание штрихов через Windows RecognizerContext (Microsoft.Ink).
# Резервный путь (используется, когда постоянный хост host.ps1 не запустился).
# Штрихи воспроизводятся в виртуальную область письма ЕДИНЫМ масштабом
# (пропорции и расположение сохраняются) — как письмо настоящим пером.
param(
    [Parameter(Mandatory = $true)][string]$InkFile,
    [Parameter(Mandatory = $true)][string]$OutFile
)
$ErrorActionPreference = "Stop"

Add-Type -Path "C:\Program Files\Common Files\Microsoft Shared\INK\Microsoft.Ink.dll"
Add-Type -AssemblyName System.Drawing

$j = Get-Content $InkFile -Raw | ConvertFrom-Json
$strokesJson = $j.strokes

$canvasW = 1.0; $canvasH = 1.0
try { $canvasW = [double]$j.canvasW; $canvasH = [double]$j.canvasH } catch {}

# область письма (как в host.ps1) + преобразование px -> ink (HIMETRIC, 96 dpi)
$WA_W = 880.0; $WA_H = 560.0
$INK_PER_PX = 2540.0 / 96.0
$scale = [Math]::Min($WA_W / [Math]::Max($canvasW, 1), $WA_H / [Math]::Max($canvasH, 1))
$cx = $WA_W / 2.0; $cy = $WA_H / 2.0

function Convert-Stroke($s) {
    $n = $s.pts.Count
    $pts = New-Object 'System.Drawing.Point[]' $n
    for ($k = 0; $k -lt $n; $k++) {
        $px = $cx + ($s.pts[$k][0] - $canvasW / 2.0) * $scale
        $py = $cy + ($s.pts[$k][1] - $canvasH / 2.0) * $scale
        $pts[$k] = New-Object System.Drawing.Point `
            ([int][Math]::Round($px * $INK_PER_PX)), ([int][Math]::Round($py * $INK_PER_PX))
    }
    return $pts
}

$ink = New-Object Microsoft.Ink.Ink

# штрихи создаются в порядке следования; id присваиваются по порядку
# ВАЖНО: CreateStroke принимает массив СТРУКТУР Point; плоский int[]
# маршалится как массив точек (X=число, Y=0) — распознаватель видит мусор.
$strokeIds = @()
foreach ($s in $strokesJson) {
    $stroke = $ink.CreateStroke((Convert-Stroke $s))
    $strokeIds += $stroke.Id
}

# общее распознавание всех штрихов сразу
$rc = New-Object Microsoft.Ink.RecognizerContext
$rc.Strokes = $ink.Strokes
$mode = [Microsoft.Ink.RecognitionModes]0
$result = $rc.Recognize([ref]$mode)
$full = if ($result -and $result.TopAlternate) { $result.TopAlternate.ToString() } else { "" }
$lines = @()
$lines += ("FULL=" + $full)

# распознавание каждого штриха отдельно (свой Ink на штрих)
$i = 0
foreach ($s in $strokesJson) {
    $one = New-Object Microsoft.Ink.Ink
    $null = $one.CreateStroke((Convert-Stroke $s))
    $rc2 = New-Object Microsoft.Ink.RecognizerContext
    $rc2.Strokes = $one.Strokes
    $m2 = [Microsoft.Ink.RecognitionModes]0
    $r2 = $rc2.Recognize([ref]$m2)
    $top2 = if ($r2 -and $r2.TopAlternate) { $r2.TopAlternate.ToString() } else { "" }
    $lines += ("STROKE " + $i + " " + $top2)
    $i++
}
[System.IO.File]::WriteAllLines($OutFile, $lines)
