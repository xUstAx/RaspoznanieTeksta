# Встраивает листинги исходников в docs/code-reference.html и добавляет
# интерактив: клик по названию функции -> подсветка строки в листинге,
# кнопка "Вернуться" -> возврат к строке таблицы.
# Запуск: powershell -File docs\build-code-listings.ps1
$ErrorActionPreference = 'Stop'

$root = Split-Path $PSScriptRoot -Parent
$doc  = Join-Path $root 'docs\code-reference.html'
$c    = [IO.File]::ReadAllText($doc, [Text.Encoding]::UTF8)

# уже собрано?
if ($c -match 'id="src-main"') { Write-Host 'Листинги уже вставлены — выход.'; exit 0 }

function Esc([string]$s) {
  $s.Replace('&','&amp;').Replace('<','&lt;').Replace('>','&gt;')
}

# id карточки -> список исходников
$map = [ordered]@{
  'main'             = @('src\main\java\raspoznanieteksta\Main.java')
  'drawpanel'        = @('src\main\java\raspoznanieteksta\DrawPanel.java')
  'imageprocessor'   = @('src\main\java\raspoznanieteksta\ImageProcessor.java')
  'featureops'       = @('src\main\java\raspoznanieteksta\FeatureOps.java')
  'recognitionengine'= @('src\main\java\raspoznanieteksta\RecognitionEngine.java')
  'neuralengine'     = @('src\main\java\raspoznanieteksta\NeuralEngine.java')
  'ensembleengine'   = @('src\main\java\raspoznanieteksta\EnsembleEngine.java')
  'formulalayout'    = @('src\main\java\raspoznanieteksta\FormulaLayout.java')
  'mathmlbuilder'    = @('src\main\java\raspoznanieteksta\MathMlBuilder.java')
  'wordbridge'       = @('src\main\java\raspoznanieteksta\WordBridge.java')
  'windowsinkbridge' = @('src\main\java\raspoznanieteksta\WindowsInkBridge.java')
  'sample'           = @('src\main\java\raspoznanieteksta\Sample.java',
                         'src\main\java\raspoznanieteksta\SampleBase.java')
  'samplegenerator'  = @('src\main\java\raspoznanieteksta\SampleGenerator.java')
  'mainframe'        = @('src\main\java\raspoznanieteksta\MainFrame.java')
  'ps1'              = @('ink\recognize.ps1')
}

# --- CSS (исправление наложения + листинги + подсветка) ---
$css = @'
<style id="codebox-style">
  /* исправление наложения длинных сигнатур в первой колонке */
  table.fn td:first-child { white-space: normal !important; }
  details.codebox {
    margin: 14px 0 4px; border: 1px solid var(--border); border-radius: 10px;
    background: var(--card); overflow: hidden;
  }
  details.codebox summary {
    cursor: pointer; padding: 9px 14px; font-weight: 600;
    color: var(--accent); user-select: none; list-style-position: inside;
  }
  details.codebox[open] summary { border-bottom: 1px solid var(--border); }
  pre.src {
    margin: 0; border-radius: 0; max-height: 72vh; overflow: auto;
    counter-reset: srcline; font-size: .78rem; tab-size: 4;
  }
  pre.src span.line { display: block; counter-increment: srcline; white-space: pre; }
  pre.src span.line::before {
    content: counter(srcline); display: inline-block; width: 3em; margin-right: 1.1em;
    text-align: right; color: #54708a; user-select: none; flex: none;
  }
  pre.src span.hl-line {
    background: rgba(255, 213, 79, .28); outline: 1px solid #e4c65a;
  }
  .fnlink { color: inherit; cursor: pointer; }
  .fnlink:hover code { background: #ffe9a8; }
  .fnlink code::after { content: " ⤳ код"; font-size: .72em; color: #b8860b; }
  #backToFn {
    position: fixed; left: 50%; transform: translateX(-50%); bottom: 18px;
    display: none; z-index: 60; background: var(--accent); color: #fff;
    border: none; border-radius: 20px; padding: 8px 20px; cursor: pointer;
    box-shadow: 0 2px 10px rgba(0,0,0,.25); font-size: .9rem; font-family: inherit;
  }
  #backToFn:hover { filter: brightness(1.12); }
</style>
'@

# --- JS: клик по функции -> строка кода; кнопка возврата ---
$js = @'
<script id="codebox-script">
(function () {
  var btn = document.createElement('button');
  btn.id = 'backToFn';
  btn.textContent = '↩ Вернуться к описанию функции';
  document.body.appendChild(btn);

  var currentRow = null, currentLine = null;

  var STOP = { String:1, int:1, double:1, List:1, Map:1, Set:1, Double:1, Float:1,
    BufferedImage:1, Entry:1, Predicate:1, Void:1, File:1, Path:1, boolean:1,
    static:1, public:1, private:1, new:1, return:1 };

  function tokens(q) {
    return (q.match(/[A-Za-z_][A-Za-z0-9_]*/g) || []).filter(function (t) { return !STOP[t]; });
  }
  function paramCount(t) {
    var i = t.indexOf('('); if (i < 0) return -1;
    var d = 0, c = 1;
    for (var j = i + 1; j < t.length; j++) {
      var ch = t.charAt(j);
      if (ch === '(') d++;
      else if (ch === ')') { if (d === 0) return c; d--; }
      else if (ch === ',' && d === 0) c++;
    }
    return -1;
  }
  function nameOf(q) {
    var m = q.match(/([A-Za-z_][A-Za-z0-9_]*)\s*=/);          // поле: baseFile = ...
    if (m) return m[1];
    m = q.match(/([A-Za-z_][A-Za-z0-9_]*)\s*\(/);             // функция: foo(...)
    if (m) return m[1];
    m = q.match(/([A-Za-z_][A-Za-z0-9_]*)/);                  // константа/класс
    return m ? m[1] : null;
  }

  function clearHl() {
    if (currentLine) { currentLine.classList.remove('hl-line'); currentLine = null; }
    btn.style.display = 'none';
  }

  function jump(row, fname, q) {
    clearHl();
    var pre = row.closest('.filecard').querySelector('pre.src');
    if (!pre) return;
    pre.closest('details').open = true;
    var pc = paramCount(q), tk = tokens(q);
    var best = null, bestScore = -1;
    pre.querySelectorAll('span.line').forEach(function (ln) {
      var t = ln.textContent;
      if (!new RegExp('\\b' + fname + '\\b').test(t)) return;
      var s = 10;
      if (pc >= 0) { var lp = paramCount(t); if (lp >= 0) s += (lp === pc) ? 5 : -3; }
      tk.forEach(function (tok) { if (t.indexOf(tok) >= 0) s += 1; });
      if (s > bestScore) { bestScore = s; best = ln; }
    });
    if (!best) return;
    best.classList.add('hl-line');
    currentLine = best; currentRow = row;
    btn.style.display = 'block';
    best.scrollIntoView({ block: 'center', behavior: 'smooth' });
  }

  document.querySelectorAll('.filecard').forEach(function (card, ci) {
    var pre = card.querySelector('pre.src');
    if (!pre) return;
    card.querySelectorAll('table.fn tbody tr, table.fn tr').forEach(function (row) {
      var codeEl = row.querySelector('td:first-child code');
      if (!codeEl || row.querySelector('.fnlink')) return;
      var q = codeEl.textContent.trim();
      var fname = nameOf(q);
      if (!fname) return;
      var a = document.createElement('a');
      a.className = 'fnlink';
      a.title = 'Показать в листинге кода';
      codeEl.parentNode.insertBefore(a, codeEl);
      a.appendChild(codeEl);
      a.addEventListener('click', function () { jump(row, fname, q); });
    });
  });

  btn.addEventListener('click', function () {
    var row = currentRow;
    clearHl();
    if (row) row.scrollIntoView({ block: 'center', behavior: 'smooth' });
  });
})();
</script>
'@

# --- вставка CSS и JS ---
$c = $c.Replace('</head>', $css + "`n</head>")
$c = $c.Replace('</body>', $js + "`n</body>")

# --- листинги: строки -> <span class="line"> ---
function BuildPre([string[]]$files, [string]$cardId) {
  $sb = New-Object System.Text.StringBuilder
  $first = $true
  foreach ($f in $files) {
    $full = Join-Path $root $f
    if (-not (Test-Path $full)) { Write-Host "НЕТ ФАЙЛА: $full"; continue }
    if (-not $first) { [void]$sb.Append('<span class="line"></span>') }
    $first = $false
    $src = [IO.File]::ReadAllText($full, [Text.Encoding]::UTF8)
    $lines = $src -replace "`r`n", "`n" -split "`n"
    foreach ($ln in $lines) {
      [void]$sb.Append('<span class="line">').Append([System.Net.WebUtility]::HtmlEncode($ln)).Append('</span>')
    }
  }
  return $sb.ToString()
}

function InsertBox([string]$text, [string]$cardId, [string]$box) {
  $h = $text.IndexOf('<h2 id="' + $cardId + '"')
  if ($h -lt 0) { throw "карточка $cardId не найдена" }
  $pos = $h
  while ($true) {
    $pos = $text.IndexOf('</div>', $pos + 1)
    if ($pos -lt 0) { throw "закрытие $cardId не найдено" }
    $after = $text.Substring($pos + 6)
    if ($after -match '^\s*\r?\n\s*<!--') { break }
  }
  return $text.Substring(0, $pos) + $box + $text.Substring($pos)
}

foreach ($k in $map.Keys) {
  $files = $map[$k]
  $names = ($files | ForEach-Object { Split-Path $_ -Leaf }) -join ' + '
  $inner = BuildPre $files $k
  $box = '<details class="codebox"><summary>Листинг кода: ' + $names + '</summary>' +
         '<pre class="src" id="src-' + $k + '"><code>' + $inner + '</code></pre></details>'
  $c = InsertBox $c $k $box
  Write-Host "вставлен листинг: $k ($names)"
}

[IO.File]::WriteAllText($doc, $c, (New-Object System.Text.UTF8Encoding($false)))
Write-Host "Готово: $doc ($([Math]::Round((Get-Item $doc).Length/1KB)) КБ)"
