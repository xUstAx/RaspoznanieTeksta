"""Числа и пути, которыми пользуются тексты отчёта.

Всё, что можно взять из кода проекта или из результатов прогонов, берётся
здесь, а не пишется в тексте руками: при изменении проекта числа в отчёте
меняются сами (после повторного запуска проб и сборки).
"""
import csv
import os
import re
import struct

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC = os.path.join(ROOT, "src", "main", "java", "formulagen")
TEST = os.path.join(ROOT, "src", "test", "java", "formulagen")
FIG = os.path.join(HERE, "figures")
NN = os.path.join(HERE, "nn_metrics")
CHECKS = os.path.join(HERE, "checks")
TEMPLATE = os.path.join(ROOT, "NEWУстименко445Курсовая.docx")

DISCIPLINE = "Компьютерная графика"
YEAR = "2026"
AUTHOR = ("ст.гр.445", "Устименко Е.В.")
TEACHER_LINES = []          # блок «Проверил» на титуле оставлен пустым: заполняет автор работы
THEME = "Редактор математических формул"
ACCESSED = "дата обращения: 23.12.2026"      # день проверки ссылок

# порядок нумерации — по первому упоминанию в тексте
SOURCES = [
    "Write an equation or formula in Word : справка Microsoft. – URL: "
    "https://support.microsoft.com/en-us/word/training/write-an-equation-or-formula (" + ACCESSED + ").",
    "Sargent M. UnicodeMath: A Nearly Plain-Text Encoding of Mathematics : Unicode Technical Note #28. – URL: "
    "https://www.unicode.org/notes/tn28/UTN28-PlainTextMath.pdf (" + ACCESSED + ").",
    "ECMA-376 Office Open XML File Formats. Part 1: Fundamentals and Markup Language Reference / "
    "ECMA International. – 5th ed. – 2012. – URL: "
    "https://www.ecma-international.org/publications-and-standards/standards/ecma-376/ (" + ACCESSED + ").",
    "Mathematical Markup Language (MathML) Version 3.0 : W3C Recommendation 10 November 2010 / W3C. – URL: "
    "https://www.w3.org/TR/MathML3/ (" + ACCESSED + ").",
    "Java Platform, Standard Edition 25 API Specification : документация Oracle. – URL: "
    "https://docs.oracle.com/en/java/javase/25/docs/api/ (" + ACCESSED + ").",
    "JavaFX API Documentation : OpenJFX. – URL: https://openjfx.io/javadoc/ (" + ACCESSED + ").",
    "Apache Maven Project : сайт проекта. – URL: https://maven.apache.org/ (" + ACCESSED + ").",
    "JUnit 5 : сайт проекта. – URL: https://junit.org/junit5/ (" + ACCESSED + ").",
    "FlatLaf – Flat Look and Feel : FormDev Software. – URL: https://www.formdev.com/flatlaf/ ("
    + ACCESSED + ").",
    "JLatexMath – a Java API to render LaTeX : репозиторий GitHub. – URL: "
    "https://github.com/opencollab/jlatexmath (" + ACCESSED + ").",
    "Eclipse Deeplearning4j : документация. – URL: https://deeplearning4j.konduit.ai/ (" + ACCESSED + ").",
    "Hochreiter S., Schmidhuber J. Long Short-Term Memory // Neural Computation. – 1997. – Vol. 9, "
    "№ 8. – P. 1735–1780. – DOI 10.1162/neco.1997.9.8.1735.",
    "Kingma D. P., Ba J. Adam: A Method for Stochastic Optimization // 3rd International Conference on "
    "Learning Representations (ICLR 2015). – San Diego, 2015. – arXiv:1412.6980.",
    "Knuth D. E. The TeXbook. – Reading, MA : Addison-Wesley, 1984. – 483 p.",
]

# порядок файлов в приложении А — по ходу данных: дерево, разбор, запись, русский текст, блоки, графика, окно
FILES = ["FormulaException.java", "Ast.java", "Lexer.java", "Parser.java", "MathMlGen.java", "LatexGen.java",
         "SynGen.java", "RuGen.java", "FormulaGenerator.java", "RuWords.java", "Tagging.java", "DictTagger.java",
         "NnTagger.java", "DatasetGen.java", "Assembler.java", "RuEngine.java", "Block.java", "Blocks.java",
         "BlockPanel.java", "Ribbon.java", "TileButton.java", "Icons.java", "FormulaImage.java",
         "PreviewPanel.java", "Theme.java", "WordBridge.java", "ImageExport.java", "Main.java"]

# назначения файлов для таблицы «состав листинга» (первое предложение Javadoc не всегда говорит о роли)
ABOUT = {
    "FormulaException.java": "Исключение с понятным сообщением: описание формулы не разобрано.",
    "Ast.java": "Узлы дерева формулы: 13 записей в закрытом интерфейсе Ast и общие помощники.",
    "Lexer.java": "Лексер: строку описания превращает в токены, узнаёт имена символов и функций.",
    "Parser.java": "Рекурсивный нисходящий парсер: токены компактного синтаксиса превращает в дерево Ast.",
    "MathMlGen.java": "Генератор Presentation MathML для Word и линейной записи формулы.",
    "LatexGen.java": "Генератор LaTeX из дерева — вход для рисованного предпросмотра.",
    "SynGen.java": "Генератор компактного синтаксиса из дерева (обратный ход к тексту).",
    "RuGen.java": "Генератор русского описания из дерева (обратный ход к тексту).",
    "FormulaGenerator.java": "Публичный фасад: описание, MathML, линейная запись, буфер обмена, Word.",
    "RuWords.java": "Роли слов русского описания (19 ролей) и словарь «слово → роль» (148 слов).",
    "Tagging.java": "Интерфейс разметчика ролей и запись размеченного предложения.",
    "DictTagger.java": "Словарный разметчик: дополнительные слова, словарь, знаки, буквы и цифры в тексте.",
    "NnTagger.java": "Нейросетевой разметчик ролей: LSTM на DL4J, обучение, сохранение и загрузка.",
    "DatasetGen.java": "Генератор синтетических обучающих описаний и разбиение текста на слова.",
    "Assembler.java": "Сборка дерева формулы из размеченных слов русского описания.",
    "RuEngine.java": "Гибридный движок русского разбора: словарь, для незнакомых слов — сеть.",
    "Block.java": "Модель блока: виды, слоты, каталог шаблонов ленты.",
    "Blocks.java": "Перевод «дерево формулы ↔ блоки» в обе стороны.",
    "BlockPanel.java": "Панель блоков на JavaFX: рамки со слотами, поля, вставка, удаление, перетаскивание.",
    "Ribbon.java": "Лента блоков: плитки с рисунками структур, списки видов, палитра «Ещё».",
    "TileButton.java": "Плитка ленты в стиле Office: рисунок, подпись в 1–2 строки, стрелка.",
    "Icons.java": "Рисованные значки: формулы (JLatexMath) и векторные (Java2D) с запасом 2×.",
    "FormulaImage.java": "Формула картинкой: рендер JLatexMath в AWT и перевод картинки в JavaFX.",
    "PreviewPanel.java": "Предпросмотр: рисованная формула и подпись — линейная запись.",
    "Theme.java": "Пресеты оформления, таблица стилей из палитры FlatLaf, масштаб и их запоминание.",
    "WordBridge.java": "Мост в Word: MathML внутри HTML — в буфер обмена и в файл.",
    "ImageExport.java": "Формула рисунком: файл PNG (300 dpi), рисунок в буфере, запуск Mathcad.",
    "Main.java": "Окно JavaFX: три представления формулы, режимы, история, масштаб, обучение сети.",
}


def read_lines(path):
    with open(path, encoding="utf-8") as f:
        lines = f.read().split("\n")
    if lines and lines[-1] == "":
        lines.pop()
    return lines


def tsv(path):
    with open(path, encoding="utf-8") as f:
        return list(csv.DictReader(f, delimiter="\t"))


def ru(n):
    """Целое число с неразрывными пробелами между разрядами."""
    return "{:,}".format(int(n)).replace(",", "\u00a0")


def f1(x):
    return ("%.1f" % x).replace(".", ",")


def project():
    p = {"files": FILES}
    p["file_lines"] = {f: len(read_lines(os.path.join(SRC, f))) for f in FILES}
    p["main_lines"] = sum(p["file_lines"].values())
    on_disk = sorted(f for f in os.listdir(SRC) if f.endswith(".java"))
    assert on_disk == sorted(FILES), "состав src/main изменился: %s" % (set(on_disk) ^ set(FILES))
    tests = {}
    test_files = sorted(f for f in os.listdir(TEST) if f.endswith(".java"))
    for f in test_files:
        n = len(re.findall(r"@Test\b", "\n".join(read_lines(os.path.join(TEST, f)))))
        if n:  # Fx.java — помощник запуска JavaFX без экрана, тестов в нём нет
            tests[f] = n
    p["tests"] = tests
    p["test_classes"] = len(tests)
    p["tests_total"] = sum(tests.values())
    p["test_files"] = len(test_files)
    p["test_lines"] = sum(len(read_lines(os.path.join(TEST, f))) for f in test_files)
    pom = open(os.path.join(ROOT, "pom.xml"), encoding="utf-8").read()
    p["versions"] = {k: re.search(r"<artifactId>%s</artifactId>\s*<version>([^<]+)</version>" % k, pom).group(1)
                     for k in ("junit-jupiter", "deeplearning4j-nn", "jlatexmath", "flatlaf", "javafx-controls")}
    p["java"] = re.search(r"<maven.compiler.release>([^<]+)<", pom).group(1)
    p["png"] = png_info()
    return p


def png_info():
    """Рисунок figures/screen_10_png.png: ширина и высота (заголовок IHDR) и разрешение
    (блок pHYs, пикселей на метр). Файл пишет checks/FigWindow.java тем же методом, что и кнопка
    «Сохранить PNG»; если блока pHYs в файле нет, сборка останавливается здесь."""
    path = os.path.join(FIG, "screen_10_png.png")
    with open(path, "rb") as f:
        data = f.read()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise RuntimeError("%s — не PNG; снимите рисунки заново (Курсовая/README.md)" % path)
    info = dict(zip(("width", "height"), struct.unpack(">II", data[16:24])))
    at = 8
    while at + 12 <= len(data):
        length, kind = struct.unpack(">I4s", data[at:at + 8])
        if kind == b"pHYs":
            x, y, unit = struct.unpack(">IIB", data[at + 8:at + 17])
            if unit != 1 or x != y:
                raise RuntimeError("в %s неожиданный блок pHYs" % path)
            info["per_meter"] = x
            return info
        if kind == b"IDAT":
            break
        at += 12 + length
    raise RuntimeError("в %s нет блока pHYs — разрешение рисунка" % path)


def nn():
    d = {}
    report = open(os.path.join(NN, "nn_report.txt"), encoding="utf-8").read()

    def grab(pattern, cast=str):
        m = re.search(pattern, report)
        if not m:
            raise RuntimeError("в nn_report.txt нет строки для %r" % pattern)
        return cast(m.group(1))

    d["train_n"] = grab(r"train\s+: описаний (\d+)", int)
    d["train_words"] = grab(r"train\s+: описаний \d+, слов (\d+)", int)
    d["train_avg"] = grab(r"train\s+:.*?средняя длина ([\d.]+)", float)
    d["train_min"] = grab(r"train\s+:.*?длина (\d+)\.\.", int)
    d["train_max"] = grab(r"train\s+:.*?длина \d+\.\.(\d+)", int)
    d["train_uniq"] = grab(r"train\s+:.*?различных текстов (\d+)", int)
    d["holdout_n"] = grab(r"holdout\s+: описаний (\d+)", int)
    d["holdout_words"] = grab(r"holdout\s+: описаний \d+, слов (\d+)", int)
    d["distinct_words"] = grab(r"различных слов в train = (\d+)", int)
    d["vocab"] = grab(r"vocabSize \(включая <unk>\) = (\d+)", int)
    d["dict"] = grab(r"RuWords\.DICT\.size = (\d+)", int)
    d["params_lstm"] = grab(r"paramLayer0=(\d+)", int)
    d["params_out"] = grab(r"paramLayer1=(\d+)", int)
    d["params"] = grab(r"total=(\d+)", int)
    d["fit_seconds"] = grab(r"суммарное время fit: ([\d.]+) с", float)
    d["epochs"] = len(tsv(os.path.join(NN, "nn_metrics.tsv")))
    d["epoch_seconds"] = d["fit_seconds"] / d["epochs"]
    d["same_formula"] = grab(r"формулы совпали (\d+) из", int)
    d["natural_n"] = grab(r"формулы совпали \d+ из (\d+)", int)
    d["same_roles"] = grab(r"роли слов совпали (\d+) из", int)
    d["natural_words"] = grab(r"роли слов совпали \d+ из (\d+)", int)
    d["natural_errors"] = grab(r"ошибок сборки (\d+)", int)
    d["roles_same_pct"] = 100.0 * d["same_roles"] / d["natural_words"]
    rows = tsv(os.path.join(NN, "nn_metrics.tsv"))
    d["epochs_table"] = [r for r in rows if r["epoch"] in ("1", "2", "5", "10", "15")]
    d["holdout_final"] = grab(r"слов в контрольной выборке: (\d+), верно", int)
    d["holdout_wrong"] = grab(r"верно: \d+, ошибок: (\d+)", int)
    d["classes"] = tsv(os.path.join(NN, "nn_class_counts.tsv"))
    d["unused_roles"] = [c["tag"] for c in d["classes"] if c["count"] == "0"]
    d["templates"] = {r["template"]: int(r["count"]) for r in tsv(os.path.join(NN, "nn_templates.tsv"))}
    d["examples"] = tsv(os.path.join(NN, "nn_table.tsv"))
    curve = tsv(os.path.join(NN, "nn_curve.tsv"))
    d["curve"] = [r for r in curve if r["epoch"] == "1"]
    d["first_full"] = next(r["seen"] for r in d["curve"] if float(r["holdout_word_acc"]) >= 0.999999)
    d["at_100"] = next(r for r in d["curve"] if r["seen"] == "100")
    model = os.path.join(ROOT, "models", "nn-tagger.zip")
    d["model_kb"] = round(os.path.getsize(model) / 1024) if os.path.exists(model) else None
    return d


def word():
    # текст уравнения из Word содержит служебные символы \r (разделители клеток), поэтому файл
    # разбирается вручную: четыре первых поля и остаток строки
    with open(os.path.join(CHECKS, "word_check.tsv"), encoding="utf-8", newline="") as f:
        lines = f.read().split("\n")
    rows = []
    for line in lines[1:]:
        if not line.strip():
            continue
        parts = line.rstrip("\r").split("\t", 4)
        rows.append({"file": parts[0], "omaths": parts[1], "paragraphs": parts[2], "functions": parts[3]})
    d = {"formulas": len(rows)}
    d["one_equation"] = sum(1 for r in rows if r["omaths"] == "1")
    d["one_paragraph"] = sum(1 for r in rows if r["paragraphs"] == "1")
    kinds = {}
    for r in rows:
        for k in filter(None, r["functions"].split("+")):
            name = k.replace("wdOMathFunction", "")
            kinds[name] = kinds.get(name, 0) + 1
    d["kinds"] = kinds
    return d
