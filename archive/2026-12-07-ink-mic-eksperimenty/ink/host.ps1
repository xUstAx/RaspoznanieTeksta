# Постоянный скрытый хост Windows-распознавания (Microsoft.Ink, RecognizerContext).
#
# СЕРДЦЕ СХЕМЫ — СКРЫТОЕ INK-ОКНО: хост создаёт настоящую WinForms-форму
# с прикреплённым InkOverlay. С каждым запросом содержимое холста Java
# ВОСПРОИЗВОДИТСЯ в этом окне единым фиксированным масштабом (с сохранением
# пропорций и взаимного расположения штрихов) — распознаватель видит ровно
# то же, что увидел бы при письме настоящим пером в этом окне.
#
# Протокол (файлы в каталоге ink\):
#   req.json   — запрос: {"id":N,"op":"glyph"|"line"|"stop",
#                         "canvasW":px,"canvasH":px,
#                         "strokes":[{"pts":[[x,y],...]}]}
#                (координаты — пиксели холста КАК ЕСТЬ; пишется атомарно)
#   resp.txt   — ответ: строки ID=, OK=, LABEL=  (op=glyph) или
#                FULL= + STROKE i label + ALT i label (op=line); ERROR= при OK=0
#   host.alive — метка времени UTC ms каждый цикл (признак живого хоста)
#   host.ppid  — PID процесса Java; хост завершается, когда процесс исчезает
#   host.exit  — если файл существует, хост завершается
#
# Запускается скрыто через ink-host.vbs (wscript, WindowStyle 0) — окна нет
# ни при каком способе запуска приложения (javaw, IDEA, bat).

$ErrorActionPreference = 'Stop'
$dir = Split-Path $MyInvocation.MyCommand.Path -Parent
Add-Type -Path "C:\Program Files\Common Files\Microsoft Shared\INK\Microsoft.Ink.dll"
Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms

$req   = Join-Path $dir 'req.json'
$resp  = Join-Path $dir 'resp.txt'
$alive = Join-Path $dir 'host.alive'
$ppidF = Join-Path $dir 'host.ppid'
$exitF = Join-Path $dir 'host.exit'
Remove-Item $resp, $exitF -ErrorAction SilentlyContinue

$ppid = 0
if (Test-Path $ppidF) { try { $ppid = [int](Get-Content $ppidF -Raw) } catch {} }

# ---------- ink-окно ----------
# Область письма в пикселях формы (поля, чтобы штрихи не липли к краям)
$WA_X = 30; $WA_Y = 30; $WA_W = 880; $WA_H = 560

$form = New-Object System.Windows.Forms.Form
$form.Width  = $WA_W + 2 * $WA_X
$form.Height = $WA_H + 2 * $WA_Y
$form.StartPosition = 'Manual'
$form.ShowInTaskbar = $false
$form.CreateControl() | Out-Null   # создаём HANDLE, не показывая форму

# InkOverlay прикреплён к скрытому окну; сбор ввода выключен — в окно
# штрихи попадают только через воспроизведение (CreateStroke)
$overlay = New-Object Microsoft.Ink.InkOverlay($form.Handle)
$overlay.Enabled = $false

# Пиксель окна -> единицы ink-пространства (HIMETRIC, 2540 = дюйм):
# ровно то же преобразование, что делает рендерер для настоящего пера на 96 dpi
$INK_PER_PX = 2540.0 / 96.0

# Воспроизвести штрихи холста в ink-окне: единый масштаб min(WA/canvas),
# центрирование, пропорции сохранены
function Reproduce-Ink($strokesJson, [double]$canvasW, [double]$canvasH) {
    $scale = [Math]::Min($WA_W / [Math]::Max($canvasW, 1), $WA_H / [Math]::Max($canvasH, 1))
    $cx = $WA_X + $WA_W / 2.0
    $cy = $WA_Y + $WA_H / 2.0
    foreach ($s in $strokesJson) {
        $n = $s.pts.Count
        if ($n -eq 0) { continue }
        $pts = New-Object 'System.Drawing.Point[]' $n
        for ($k = 0; $k -lt $n; $k++) {
            $px = $cx + ($s.pts[$k][0] - $canvasW / 2.0) * $scale
            $py = $cy + ($s.pts[$k][1] - $canvasH / 2.0) * $scale
            $pts[$k] = New-Object System.Drawing.Point `
                ([int][Math]::Round($px * $INK_PER_PX)), ([int][Math]::Round($py * $INK_PER_PX))
        }
        $null = $overlay.Ink.CreateStroke($pts)
    }
}

function Top-Label($rc) {
    $m = [Microsoft.Ink.RecognitionModes]0
    $res = $rc.Recognize([ref]$m)
    if ($res -and $res.TopAlternate) { return $res.TopAlternate.ToString() }
    return ""
}

$pidCheckCounter = 0

while ($true) {
    [System.IO.File]::WriteAllText($alive, [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds().ToString())

    # каждые ~2 секунды: жив ли родитель (Java) и нет ли файла-сигнала выхода
    $pidCheckCounter++
    if ($pidCheckCounter -ge 60) {
        $pidCheckCounter = 0
        if (Test-Path $exitF) { break }
        if ($ppid -gt 0) {
            $p = Get-Process -Id $ppid -ErrorAction SilentlyContinue
            if (-not $p) { break }
        }
    }

    if (Test-Path $req) {
        $id = 0; $ok = 1; $err = ''
        $out = New-Object 'System.Collections.Generic.List[string]'
        try {
            $j = Get-Content $req -Raw | ConvertFrom-Json
            $id = [int]$j.id
            $op = [string]$j.op

            if ($op -eq 'stop') {
                Remove-Item $req -ErrorAction SilentlyContinue
                break
            }

            $canvasW = 1.0; $canvasH = 1.0
            try { $canvasW = [double]$j.canvasW; $canvasH = [double]$j.canvasH } catch {}

            # окно очищается и наполняется штрихами ТЕКУЩЕГО запроса
            $overlay.Ink.DeleteStrokes()
            Reproduce-Ink $j.strokes $canvasW $canvasH

            if ($op -eq 'glyph') {
                # все штрихи запроса = один глиф (буква из нескольких штрихов,
                # склеенный радикал и т.п.) — один контекст, одна метка
                $rc = New-Object Microsoft.Ink.RecognizerContext
                $rc.Strokes = $overlay.Ink.Strokes
                $m = [Microsoft.Ink.RecognitionModes]0
                $res = $rc.Recognize([ref]$m)
                $top = if ($res -and $res.TopAlternate) { $res.TopAlternate.ToString() } else { "" }
                $out.Add("LABEL=" + $top)
                # топ-альтернативы — для окна кандидатов (без уверенностей)
                try {
                    $alts = $res.GetAlternatesFromSelection(0, $overlay.Ink.Strokes.Count, 5)
                    $i = 0
                    foreach ($a in $alts) {
                        $out.Add("ALT $i " + $a.ToString())
                        $i++
                        if ($i -ge 5) { break }
                    }
                } catch {}
            }
            else {
                # op = line: вся строка целиком + метка каждого штриха отдельно
                $rcAll = New-Object Microsoft.Ink.RecognizerContext
                $rcAll.Strokes = $overlay.Ink.Strokes
                $out.Add("FULL=" + (Top-Label $rcAll))

                $i = 0
                foreach ($s in $j.strokes) {
                    # штрих i в собственном контексте (его ink-копия в окне)
                    $single = $overlay.Ink.Strokes | Select-Object -Index $i -ErrorAction SilentlyContinue
                    if ($single) {
                        $oneInk = New-Object Microsoft.Ink.Ink
                        $n = $s.pts.Count
                        $scale = [Math]::Min($WA_W / [Math]::Max($canvasW, 1), $WA_H / [Math]::Max($canvasH, 1))
                        $cx = $WA_X + $WA_W / 2.0; $cy = $WA_Y + $WA_H / 2.0
                        $pts = New-Object 'System.Drawing.Point[]' $n
                        for ($k = 0; $k -lt $n; $k++) {
                            $px = $cx + ($s.pts[$k][0] - $canvasW / 2.0) * $scale
                            $py = $cy + ($s.pts[$k][1] - $canvasH / 2.0) * $scale
                            $pts[$k] = New-Object System.Drawing.Point `
                                ([int][Math]::Round($px * $INK_PER_PX)), ([int][Math]::Round($py * $INK_PER_PX))
                        }
                        $null = $oneInk.CreateStroke($pts)
                        $rc2 = New-Object Microsoft.Ink.RecognizerContext
                        $rc2.Strokes = $oneInk.Strokes
                        $out.Add("STROKE $i " + (Top-Label $rc2))
                    }
                    $i++
                }
            }
        } catch {
            $ok = 0
            $err = $_.Exception.Message
        }

        $lines = New-Object 'System.Collections.Generic.List[string]'
        $lines.Add("ID=$id")
        $lines.Add("OK=$ok")
        if ($ok -eq 1) { foreach ($l in $out) { $lines.Add($l) } }
        else { $lines.Add("ERROR=$err") }

        # сначала ответ, потом снятие запроса: Java ждёт resp.txt
        [System.IO.File]::WriteAllText($resp, ($lines -join "`r`n") + "`r`n")
        Remove-Item $req -ErrorAction SilentlyContinue
    }

    Start-Sleep -Milliseconds 30
}
