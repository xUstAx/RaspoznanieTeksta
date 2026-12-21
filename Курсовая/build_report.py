"""Сборка пояснительных записок к курсовой работе (две версии).

Запуск из любой папки:  zcode-python -I Курсовая/build_report.py
Что делает:
  1. перерисовывает рисунки и формулы (make_figures.py);
  2. собирает полную и короткую версии docx на оформлении образца
     (NEWУстименко445Курсовая.docx в корне проекта); листинги берутся из src/;
  3. отдаёт оба файла Word (finalize_word.ps1): строит оглавление, обновляет поля,
     сообщает число страниц;
  4. перезаписывает Листинг_программы.md в корне проекта.
"""
import os
import subprocess
import sys
import zipfile

for stream in (sys.stdout, sys.stderr):      # русские сообщения в консоль — в UTF-8
    try:
        stream.reconfigure(encoding="utf-8", errors="replace")
    except (AttributeError, ValueError):
        pass

HERE = os.path.dirname(os.path.abspath(__file__))
if HERE not in sys.path:
    sys.path.insert(0, HERE)

import facts            # noqa: E402
import make_figures    # noqa: E402
from report_kit import Report, SERIF, embed_fonts, unify_fonts, read_lines   # noqa: E402

OUT_FULL = os.path.join(HERE, "Пояснительная_записка_полная.docx")
OUT_SHORT = os.path.join(HERE, "Пояснительная_записка_короткая.docx")
LISTING_MD = os.path.join(facts.ROOT, "Листинг_программы.md")


def new_report():
    r = Report(facts.TEMPLATE, facts.SRC, facts.DISCIPLINE, facts.YEAR, facts.AUTHOR, facts.TEACHER_LINES,
               test_dir=facts.TEST)
    r.title_page()
    r.toc()
    return r


def build(module, out, title):
    r = new_report()
    module.build(r)
    r.save(out, title)
    embed_fonts(out, SERIF)      # шрифт внутри файла: Word покажет его и без установки в системе
    print("собрано:", os.path.basename(out))
    for name, a, b in r.listings_log:
        print("   листинг %s: строки %d–%d (%d)" % (name, a, b, b - a + 1))
    return r


def finalize(path):
    """Оглавление и поля — настоящим Word через COM (отдельный невидимый экземпляр)."""
    rep = path + ".word.txt"
    cmd = ["powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File",
           os.path.join(HERE, "finalize_word.ps1"), "-Path", path, "-Report", rep]
    try:
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=1200)
    except (OSError, subprocess.SubprocessError) as e:
        print("Word недоступен (%s): оглавление будет предложено обновить при открытии" % e)
        mark_update_fields(path)
        return None
    if res.returncode != 0 or not os.path.exists(rep):
        print("Word не завершил обновление (код %s): %s" % (res.returncode, (res.stdout or res.stderr)[-300:]))
        mark_update_fields(path)
        return None
    info = {}
    toc, head = [], []
    for line in open(rep, encoding="utf-8"):
        parts = line.rstrip("\n").split("\t")
        if parts[0] == "T" and len(parts) >= 3:
            toc.append(("\t".join(parts[1:-1]), parts[-1]))
        elif parts[0] == "P" and len(parts) >= 5:
            head.append((parts[1], parts[2], parts[3], "\t".join(parts[4:])))
        elif len(parts) == 2:
            info[parts[0]] = parts[1]
    for title, page in toc:
        print("   оглавление: стр. %-4s %s" % (page, title))
    for n, page, style, text in head:
        if int(page) <= 2 or style.startswith("heading") or style == "TOC Heading":
            print("   абз. %-4s стр. %-4s %-12s %s" % (n, page, style, text[:70]))
    info["toc"] = toc
    return info


def mark_update_fields(path):
    """Запасной путь: Word сам предложит обновить поля при открытии файла."""
    tmp = path + ".tmp"
    with zipfile.ZipFile(path) as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
        for item in zin.infolist():
            data = zin.read(item.filename)
            if item.filename == "word/settings.xml":
                text = data.decode("utf-8")
                if "w:updateFields" not in text:
                    text = text.replace("<w:settings", "<w:settings", 1)
                    end = text.index(">", text.index("<w:settings")) + 1
                    text = text[:end] + '<w:updateFields w:val="true"/>' + text[end:]
                data = text.encode("utf-8")
            zout.writestr(item, data)
    os.replace(tmp, path)


def write_listing_md():
    """Листинг_программы.md в корне проекта — те же файлы и порядок, что в приложении А."""
    out = ["# Листинг программы «%s»" % facts.THEME, "",
           "Пояснительная записка к курсовой работе по дисциплине «%s». Программа превращает "
           "описание формулы — в компактном синтаксисе, словами на русском языке или визуальными "
           "блоками — в нативное уравнение Microsoft Word. Файлы приведены в порядке приложения А; "
           "полную записку см. в папке `Курсовая/`." % facts.DISCIPLINE, "",
           "## Состав листинга", "",
           "| Поз. | Файл | Строк | Назначение |", "|---|---|---|---|"]
    total = 0
    for i, name in enumerate(facts.FILES, 1):
        n = len(read_lines(os.path.join(facts.SRC, name)))
        total += n
        out.append("| А.%d | `src/main/java/formulagen/%s` | %d | %s |" % (i, name, n, facts.ABOUT[name]))
    out += ["", "Итого: %d файлов, %d строк основного кода." % (len(facts.FILES), total), "",
            "## Файл сборки: pom.xml", "", "```xml",
            open(os.path.join(facts.ROOT, "pom.xml"), encoding="utf-8").read().rstrip(), "```", ""]
    for i, name in enumerate(facts.FILES, 1):
        out += ["## Файл программы: src/main/java/formulagen/%s" % name, "",
                "Поз. А.%d. %s" % (i, facts.ABOUT[name]), "", "```java",
                "\n".join(read_lines(os.path.join(facts.SRC, name))), "```", ""]
    for name in sorted(os.listdir(facts.TEST)):
        if name.endswith(".java"):
            out += ["## Тест: src/test/java/formulagen/%s" % name, "", "```java",
                    "\n".join(read_lines(os.path.join(facts.TEST, name))), "```", ""]
    with open(LISTING_MD, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(out).rstrip() + "\n")
    print("переписан:", os.path.basename(LISTING_MD))


def main():
    make_figures.main()
    import content_full
    import content_short
    results = {}
    for module, out, title in (
            (content_full, OUT_FULL, "Пояснительная записка к курсовой работе по дисциплине "
                                     "«%s» (полная версия)" % facts.DISCIPLINE),
            (content_short, OUT_SHORT, "Пояснительная записка к курсовой работе по дисциплине "
                                       "«%s» (короткая версия)" % facts.DISCIPLINE)):
        build(module, out, title)
        results[os.path.basename(out)] = finalize(out)
        if results[os.path.basename(out)]:
            unify_fonts(out, SERIF)   # Word при пересохранении подмешивает шрифты темы — убираем
    write_listing_md()
    for name, info in results.items():
        if info:
            print("%s: страниц %s, абзацев %s, таблиц %s, рисунков %s" % (
                name, info.get("pages"), info.get("paragraphs"), info.get("tables"),
                info.get("inline-shapes")))
    return 0


if __name__ == "__main__":
    sys.exit(main())
