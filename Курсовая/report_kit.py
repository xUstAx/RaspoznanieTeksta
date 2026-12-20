"""Сборка пояснительной записки в оформлении образца (NEWУстименко445Курсовая.docx).

Шаблон открывается как есть: styles.xml, numbering.xml, колонтитул и параметры
страницы остаются от образца, из document.xml берутся 30 абзацев титульного
листа. Остальной текст собирается стилями, определёнными здесь (все —
Times New Roman 14, интервал 1,5, абзац 360 twips, как в образце; код —
Courier New 9).
"""
import copy
import os
import re

from docx import Document
from docx.enum.style import WD_STYLE_TYPE
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Emu
from PIL import Image

TNR = "Times New Roman"
COURIER = "Courier New"
TEXT_W = 9355            # ширина текста в twips: 11906 − 1701 − 850
BODY_SZ = "28"           # 14 пт в полупунктах
CODE_SZ = "18"           # 9 пт
EQ_DPI = 300             # разрешение PNG формул из make_figures.py

# порядок дочерних элементов по схеме OOXML (Word строг к порядку)
PPR_ORDER = ["pStyle", "keepNext", "keepLines", "pageBreakBefore", "framePr", "widowControl", "numPr",
             "suppressLineNumbers", "pBdr", "shd", "tabs", "suppressAutoHyphens", "kinsoku", "wordWrap",
             "overflowPunct", "topLinePunct", "autoSpaceDE", "autoSpaceDN", "bidi", "adjustRightInd",
             "snapToGrid", "spacing", "ind", "contextualSpacing", "mirrorIndents", "suppressOverlap", "jc",
             "textDirection", "textAlignment", "textboxTightWrap", "outlineLvl", "divId", "cnfStyle", "rPr",
             "sectPr", "pPrChange"]
RPR_ORDER = ["rStyle", "rFonts", "b", "bCs", "i", "iCs", "caps", "smallCaps", "strike", "dstrike", "outline",
             "shadow", "emboss", "imprint", "noProof", "snapToGrid", "vanish", "webHidden", "color", "spacing",
             "w", "kern", "position", "sz", "szCs", "highlight", "u", "effect", "bdr", "shd", "fitText",
             "vertAlign", "rtl", "cs", "em", "lang", "eastAsianLayout", "specVanish", "oMath"]
TBLPR_ORDER = ["tblStyle", "tblpPr", "tblOverlap", "bidiVisual", "tblStyleRowBandSize", "tblStyleColBandSize",
               "tblW", "jc", "tblCellSpacing", "tblInd", "tblBorders", "shd", "tblLayout", "tblCellMar", "tblLook"]
TRPR_ORDER = ["cnfStyle", "divId", "gridBefore", "gridAfter", "wBefore", "wAfter", "cantSplit", "trHeight",
              "tblHeader", "tblCellSpacing", "jc", "hidden"]

FONTS = {"ascii": TNR, "hAnsi": TNR, "cs": TNR, "eastAsia": TNR}
CODE_FONTS = {"ascii": COURIER, "hAnsi": COURIER, "cs": COURIER, "eastAsia": TNR}
RPR_BODY = {"rFonts": FONTS, "sz": BODY_SZ, "szCs": BODY_SZ}
RPR_BOLD = {"rFonts": FONTS, "b": None, "bCs": None, "sz": BODY_SZ, "szCs": BODY_SZ}
RPR_CODE = {"rFonts": CODE_FONTS, "sz": CODE_SZ, "szCs": CODE_SZ}
SPACED = {"spacing": {"before": "0", "after": "0", "line": "240", "lineRule": "exact"}}   # низкий пустой абзац


def _fill(parent, spec, order):
    """spec — dict {имя: значение} или список пар (повторяющиеся имена возможны только в списке)."""
    items = spec.items() if isinstance(spec, dict) else spec
    for name, val in items:
        if order is not None and name not in order:
            raise ValueError("неизвестный элемент w:%s" % name)
        child = OxmlElement("w:" + name)
        if val is None:
            pass
        elif isinstance(val, str):
            child.set(qn("w:val"), val)
        elif isinstance(val, dict):
            for k, v in val.items():
                child.set(qn("w:" + k), str(v))
        elif isinstance(val, list):
            _fill(child, val, None)
        else:
            raise TypeError(val)
        parent.append(child)
    if order is not None:
        rank = {n: i for i, n in enumerate(order)}
        for k in sorted(list(parent), key=lambda e: rank[e.tag.split('}')[1]]):
            parent.append(k)


def props(tag, spec, order):
    e = OxmlElement(tag)
    _fill(e, spec, order)
    return e


def set_ppr(paragraph, spec):
    """Заменяет pPr абзаца; pStyle (если был) сохраняется."""
    p = paragraph._p
    old = p.find(qn("w:pPr"))
    if old is not None:
        p.remove(old)
    if spec:
        p.insert(0, props("w:pPr", spec, PPR_ORDER))


def define_style(doc, name, ppr, rpr, based_on="Normal", builtin=False):
    styles = doc.styles
    try:
        st = styles[name]
    except KeyError:
        st = styles.add_style(name, WD_STYLE_TYPE.PARAGRAPH)
    e = st.element
    if based_on:
        bo = e.find(qn("w:basedOn"))
        if bo is None:
            bo = OxmlElement("w:basedOn")
            e.find(qn("w:name")).addnext(bo)
        bo.set(qn("w:val"), styles[based_on].style_id)
    if builtin:
        e.attrib.pop(qn("w:customStyle"), None)
    for tag, spec, order in (("w:pPr", ppr, PPR_ORDER), ("w:rPr", rpr, RPR_ORDER)):
        old = e.find(qn(tag))
        if old is not None:
            e.remove(old)
        if spec is not None:
            e.append(props(tag, spec, order))
    return st


def first_sentence(java_path):
    """Первое предложение Javadoc перед первым объявлением типа файла."""
    with open(java_path, encoding="utf-8") as f:
        src = f.read()
    m = re.search(r"/\*\*(.*?)\*/\s*(?:@\w+(?:\([^)]*\))?\s*)*"
                  r"(?:public |final |abstract |sealed |non-sealed |static )*(?:class|interface|enum|record)\s+(\w+)",
                  src, re.S)
    if not m:
        return ""
    lines = []
    for ln in m.group(1).splitlines():
        ln = ln.strip()
        if ln.startswith("*"):
            ln = ln[1:].strip()
        if not ln or ln.startswith("@"):
            continue
        lines.append(ln)
    text = re.sub(r"\s+", " ", " ".join(lines))
    text = re.sub(r"\{@link\s+#?([\w.()]+)\}", r"\1", text).strip()
    m2 = re.match(r"(.+?[.!?])(\s|$)", text)
    return m2.group(1) if m2 else text


def read_lines(path):
    with open(path, encoding="utf-8") as f:
        lines = f.read().split("\n")
    if lines and lines[-1] == "":
        lines.pop()
    return lines


class Report:
    def __init__(self, template, src_dir, discipline, year, author=("ст.гр.445", "Устименко Е.В."),
                 teacher_lines=None, test_dir=None):
        self.src_dir = src_dir
        self.test_dir = test_dir or os.path.join(os.path.dirname(os.path.dirname(src_dir)), "test",
                                                 os.path.basename(src_dir))
        self.doc = Document(template)
        self.discipline = discipline
        self.year = year
        self.author = author
        # teacher_lines: две строки блока «Проверил» (должность/кафедра, ФИО); [] — пустые строки под заполнение
        self.teacher = list(teacher_lines) if teacher_lines else []
        body = self.doc.element.body
        kids = list(body)
        assert kids[-1].tag == qn("w:sectPr"), "последний элемент body должен быть sectPr"
        assert len(kids) >= 31, "в шаблоне ожидается не меньше 30 абзацев титульного листа"
        assert all(k.tag == qn("w:p") for k in kids[:30]), "первые 30 элементов body — абзацы титульного листа"
        last_title = "".join(t.text or "" for t in kids[29].iter(qn("w:t")))
        assert "Рязань" in last_title, "30-й абзац титульного листа — «Рязань …», а не %r" % last_title
        self.title_elems = [copy.deepcopy(k) for k in kids[:30]]
        for k in kids[:-1]:
            body.remove(k)
        self.fig_n = self.tab_n = self.lst_n = 0
        self.keys = {}
        self.listings_log = []
        self._styles()
        self.nums = self.doc.part.numbering_part.element
        existing = [int(n.get(qn("w:numId"))) for n in self.nums.findall(qn("w:num"))]
        self.num_id = (max(existing) if existing else 0) + 1
        self._numbering_template = props("w:num", [("abstractNumId", "8"),
                                                   ("lvlOverride", [("startOverride", "1")])], None)
        self._numbering_template.find(qn("w:lvlOverride")).set(qn("w:ilvl"), "0")

    # ------------------------------------------------------------ оформление

    def _styles(self):
        d = self.doc
        define_style(d, "BodyRU", {"spacing": {"after": "160", "line": "360", "lineRule": "auto"},
                                   "ind": {"firstLine": "360"}, "jc": "both"}, RPR_BODY)
        # в w:ind отступы задаются атрибутами: форму с дочерними элементами Word при
        # пересохранении молча отбрасывает (проверено на Word 16)
        define_style(d, "ListRU", {"spacing": {"after": "160", "line": "360", "lineRule": "auto"},
                                   "ind": {"left": "720", "hanging": "360"}, "jc": "both"}, RPR_BODY)
        # подзаголовок — в духе образца («Введение»): полужирный, с тем же отступом слева
        define_style(d, "Heading 2", {"keepNext": None, "keepLines": None,
                                      "spacing": {"before": "240", "after": "120", "line": "360", "lineRule": "auto"},
                                      "ind": {"left": "1271"}, "outlineLvl": "1"}, RPR_BOLD)
        define_style(d, "CodeRU", {"spacing": {"before": "0", "after": "0", "line": "240", "lineRule": "auto"},
                                   "ind": {"left": "340", "hanging": "340"}, "jc": "left"}, RPR_CODE)
        define_style(d, "CapListRU", {"keepNext": None, "spacing": {"before": "120", "after": "120", "line": "240",
                                                                    "lineRule": "auto"}, "jc": "left"}, RPR_BODY)
        define_style(d, "CapFigRU", {"spacing": {"before": "60", "after": "240", "line": "240", "lineRule": "auto"},
                                     "jc": "center"}, RPR_BODY)
        define_style(d, "PicRU", {"keepNext": None, "spacing": {"before": "120", "after": "0", "line": "240",
                                                                "lineRule": "auto"}, "jc": "center"}, RPR_BODY)
        define_style(d, "EqRU", {"tabs": [("tab", {"val": "center", "pos": "4677"}),
                                          ("tab", {"val": "right", "pos": "9355"})],
                                 "spacing": {"before": "120", "after": "120", "line": "240", "lineRule": "auto"}},
                     RPR_BODY)
        define_style(d, "FileRU", {"keepNext": None, "keepLines": None,
                                   "spacing": {"before": "240", "after": "120", "line": "240", "lineRule": "auto"},
                                   "jc": "left"}, RPR_BODY)
        cell = {"spacing": {"before": "40", "after": "40", "line": "240", "lineRule": "auto"}}
        define_style(d, "CellRU", cell, {"rFonts": FONTS, "sz": "24", "szCs": "24"})
        # оглавление: Word строит его стилями toc 1 / toc 2
        toc1 = {"tabs": [("tab", {"val": "right", "leader": "dot", "pos": "9355"})],
                "spacing": {"before": "0", "after": "60", "line": "360", "lineRule": "auto"}}
        define_style(d, "toc 1", toc1, RPR_BODY, builtin=True)
        define_style(d, "toc 2", {"tabs": toc1["tabs"], "spacing": toc1["spacing"],
                                  "ind": {"left": "360"}}, RPR_BODY, builtin=True)

    def new_list(self):
        num = copy.deepcopy(self._numbering_template)
        num.set(qn("w:numId"), str(self.num_id))
        self.nums.append(num)
        self.num_id += 1
        return self.num_id - 1

    # ------------------------------------------------------------ служебное

    def _p(self, style=None, ppr=None):
        p = self.doc.add_paragraph()
        if ppr:
            set_ppr(p, ppr)          # pStyle ниже ставится первым элементом
        if style is not None:
            p.style = self.doc.styles[style]
        return p

    def _runs(self, p, text, extra_rpr=None):
        for i, chunk in enumerate(re.split(r"\*\*(.+?)\*\*", text)):
            if not chunk:
                continue
            rpr = dict(RPR_BOLD if i % 2 else RPR_BODY)
            if extra_rpr:
                rpr.update(extra_rpr)
            r = p.add_run(chunk)
            r._r.insert(0, props("w:rPr", rpr, RPR_ORDER))
        return p

    def _key(self, kind, number, key):
        if key:
            self.keys[(kind, key)] = number
        return number

    def _resolve(self):
        pattern = re.compile(r"\{(fig|tab|lst|eq):([^}]+)\}")
        words = {"fig": "рисунок", "tab": "таблица", "lst": "листинг"}
        # «в таблице {tab:…}» → «в таблице 1»: слово уже стоит в нужном падеже, нужен только номер
        cased = re.compile(r"(\b(?:[Тт]аблиц|[Рр]исун|[Лл]истинг)\w*)\s+(?:таблица|рисунок|листинг) (\d+)")
        missing = set()

        def sub(m):
            if (m.group(1), m.group(2)) not in self.keys:
                missing.add(m.group(2))
                return m.group(0)
            n = self.keys[(m.group(1), m.group(2))]
            return ("%s %d" % (words[m.group(1)], n)) if m.group(1) in words else "(%s)" % n

        for t in self.doc.element.body.iter(qn("w:t")):
            if t.text and "{" in t.text:
                t.text = cased.sub(r"\1 \2", pattern.sub(sub, t.text))
        if missing:
            raise RuntimeError("в тексте есть ссылки без цели: %s" % sorted(missing))

    # ------------------------------------------------------------ титул и оглавление

    def title_page(self):
        """Абзацы 0–29 образца с подстановкой дисциплины, года и блока «Проверил»."""
        body = self.doc.element.body
        sect = body.find(qn("w:sectPr"))
        elems = [copy.deepcopy(e) for e in self.title_elems]

        def set_text(p, text):
            ts = [t for r in p.findall(qn("w:r")) for t in r.findall(qn("w:t"))]
            ts[0].text = text
            for t in ts[1:]:
                t.text = ""

        set_text(elems[11], "«%s»" % self.discipline)
        set_text(elems[17], self.author[0])
        set_text(elems[18], self.author[1])
        lines = (self.teacher + ["", ""])[:2]
        for idx, value in zip((20, 21), lines):
            p = elems[idx]
            for r in p.findall(qn("w:r")):
                p.remove(r)
            r = OxmlElement("w:r")
            r.append(props("w:rPr", {"rFonts": FONTS, "sz": BODY_SZ, "szCs": BODY_SZ, "u": "single"}, RPR_ORDER))
            t = OxmlElement("w:t")
            t.set(qn("xml:space"), "preserve")
            t.text = value if value else " " * 30
            r.append(t)
            p.append(r)
        set_text(elems[29], "Рязань %s" % self.year)
        for e in elems:
            sect.addprevious(e)

    def toc(self, title="Содержание"):
        """Заголовок оглавления (стиль образца «TOC Heading», вне самого оглавления) и поле TOC."""
        p = self._p("TOC Heading", {"pageBreakBefore": None})
        self._runs(p, title, {"b": None, "bCs": None, "color": "000000"})
        p1 = self._p("toc 1")
        self._fld(p1, "begin")
        self._fld(p1, None, ' TOC \\o "1-2" \\h \\z \\u ')
        self._fld(p1, "separate")
        p1.add_run("Оглавление: в Word нажмите F9 (обновить поле).")
        p2 = self._p("toc 1")
        self._fld(p2, "end")

    @staticmethod
    def _fld(p, kind, instr=None):
        r = p.add_run()
        if instr is not None:
            e = OxmlElement("w:instrText")
            e.set(qn("xml:space"), "preserve")
            e.text = instr
        else:
            e = OxmlElement("w:fldChar")
            e.set(qn("w:fldCharType"), kind)
        r._r.append(e)

    # ------------------------------------------------------------ текст

    def h1(self, text, new_page=True):
        p = self._p(ppr={"pageBreakBefore": None} if new_page else None)
        p.style = self.doc.styles["heading 1"]
        self._runs(p, text)
        return p

    def h2(self, text):
        p = self._p()
        p.style = self.doc.styles["heading 2"]
        self._runs(p, text)
        return p

    def p(self, text, keep_next=False):
        p = self._p(ppr={"keepNext": None} if keep_next else None)
        p.style = self.doc.styles["BodyRU"]
        self._runs(p, text)
        return p

    def lead(self, text):
        """Строка без выравнивания по ширине, как «Вариант задания: …» в образце."""
        p = self._p(ppr={"jc": "left"})
        p.style = self.doc.styles["BodyRU"]
        self._runs(p, text)
        return p

    def numbered(self, items):
        num = self.new_list()
        for it in items:
            p = self._p(ppr={"numPr": [("ilvl", "0"), ("numId", str(num))]})
            p.style = self.doc.styles["ListRU"]
            self._runs(p, it)

    def sources(self, items):
        """Список использованных источников: записи с висячим отступом, без отбивки между ними."""
        for i, s in enumerate(items, 1):
            p = self._p(ppr={"spacing": {"before": "0", "after": "0"},
                             "ind": {"left": "709", "hanging": "709"}, "jc": "both"})
            p.style = self.doc.styles["BodyRU"]
            self._runs(p, "[%d] %s" % (i, s))

    def gap(self):
        """Низкий пустый абзац (после таблицы или листинга)."""
        p = self._p(ppr=SPACED)
        p.style = self.doc.styles["BodyRU"]
        return p

    # ------------------------------------------------------------ объекты

    def figure(self, path, caption, width_cm=16.5, key=None):
        self.fig_n += 1
        p = self._p()
        p.style = self.doc.styles["PicRU"]
        p.add_run().add_picture(path, width=Cm(width_cm))
        c = self._p()
        c.style = self.doc.styles["CapFigRU"]
        self._runs(c, "Рисунок %d – %s" % (self.fig_n, caption))
        return self._key("fig", self.fig_n, key)

    def table(self, caption, header, rows, widths_cm, key=None, center_cols=(), size_pt=12):
        self.tab_n += 1
        c = self._p()
        c.style = self.doc.styles["CapListRU"]
        self._runs(c, "Таблица %d – %s" % (self.tab_n, caption))
        t = self.doc.add_table(rows=1 + len(rows), cols=len(widths_cm))
        border = {"val": "single", "sz": "4", "space": "0", "color": "auto"}
        borders = [(side, border) for side in ("top", "left", "bottom", "right", "insideH", "insideV")]
        spec = {"tblW": {"w": str(TEXT_W), "type": "dxa"}, "jc": "center", "tblBorders": borders,
                "tblLayout": {"type": "fixed"},
                "tblCellMar": [("top", {"w": "40", "type": "dxa"}), ("left", {"w": "80", "type": "dxa"}),
                               ("bottom", {"w": "40", "type": "dxa"}), ("right", {"w": "80", "type": "dxa"})]}
        t._tbl.replace(t._tbl.tblPr, props("w:tblPr", spec, TBLPR_ORDER))
        for i, w in enumerate(widths_cm):
            t.columns[i].width = Cm(w)
        sz = {"sz": str(size_pt * 2), "szCs": str(size_pt * 2)}
        for ri, row in enumerate([header] + list(rows)):
            tr = t.rows[ri]
            tr._tr.insert(0, props("w:trPr", {"cantSplit": None, "tblHeader": None} if ri == 0 else {"cantSplit": None},
                                   TRPR_ORDER))
            for ci, val in enumerate(row):
                cell = tr.cells[ci]
                cell.width = Cm(widths_cm[ci])
                para = cell.paragraphs[0]
                if ri == 0 or ci in center_cols:
                    para.alignment = WD_ALIGN_PARAGRAPH.CENTER
                self._runs(para, str(val), extra_rpr=dict(sz, b=None, bCs=None) if ri == 0 else sz)
        self.gap()
        return self._key("tab", self.tab_n, key)

    def equation(self, path, number):
        p = self._p()
        p.style = self.doc.styles["EqRU"]
        p.add_run().add_tab()
        with Image.open(path) as im:
            px_w = im.size[0]
        p.add_run().add_picture(path, width=Emu(int(px_w * 914400 / EQ_DPI)))
        p.add_run().add_tab()
        self._runs(p, "(%s)" % number)
        return p

    # ------------------------------------------------------------ листинги

    def _src(self, name, folder="main"):
        return os.path.join(self.test_dir if folder == "test" else self.src_dir, name)

    def code_lines(self, lines, keep=False):
        n = len(lines)
        for i, ln in enumerate(lines):
            ppr = None
            if keep:
                ppr = {"keepNext": None, "keepLines": None} if i < n - 1 else {"keepLines": None}
            p = self._p(ppr=ppr)
            p.style = self.doc.styles["CodeRU"]
            p.add_run(ln.replace("\t", "    ") if ln.strip() else " ")

    def fragment(self, name, start, end, folder="main"):
        """Строки файла: с единственной строки, содержащей start, до первой за ней, содержащей end."""
        lines = read_lines(self._src(name, folder))
        starts = [i for i, ln in enumerate(lines) if start in ln]
        if len(starts) != 1:
            raise RuntimeError("%s: начало фрагмента %r найдено %d раз" % (name, start, len(starts)))
        s = starts[0]
        e = next((i for i in range(s, len(lines)) if end in lines[i]), None)
        if e is None:
            raise RuntimeError("%s: конец фрагмента %r не найден" % (name, end))
        self.listings_log.append((name, s + 1, e + 1))
        return lines[s:e + 1]

    def listing_parts(self, caption, parts, key=None):
        """Листинг из нескольких фрагментов (файл, начало, конец[, main|test]), разделённых пустой строкой."""
        self.lst_n += 1
        c = self._p()
        c.style = self.doc.styles["CapListRU"]
        self._runs(c, "Листинг %d – %s" % (self.lst_n, caption))
        lines = []
        for i, part in enumerate(parts):
            if i:
                lines.append("")
            lines += self.fragment(*part)
        self.code_lines(lines, keep=len(lines) <= 40)
        self.gap()
        return self._key("lst", self.lst_n, key)

    def listing(self, caption, name, start, end, key=None, folder="main"):
        return self.listing_parts(caption, [(name, start, end, folder)], key)

    def appendix_files(self, letter, files):
        """Полный листинг: заголовок «А.n Файл …» и все строки файла."""
        for i, name in enumerate(files, 1):
            h = self._p()
            h.style = self.doc.styles["FileRU"]
            self._runs(h, "%s.%d Файл %s" % (letter, i, name))
            self.code_lines(read_lines(self._src(name)))

    def listing_composition(self, letter, files, descriptions=None):
        """Строки таблицы «состав листинга»: номер, файл, строк, назначение."""
        descriptions = descriptions or {}
        rows = []
        for i, name in enumerate(files, 1):
            rows.append(["%s.%d" % (letter, i), name, str(len(read_lines(self._src(name)))),
                         descriptions.get(name) or first_sentence(self._src(name)) or "—"])
        return rows

    # ------------------------------------------------------------ сохранение

    def save(self, path, title):
        self._resolve()
        cp = self.doc.core_properties
        cp.title = title
        cp.subject = "Пояснительная записка к курсовой работе по дисциплине «%s»" % self.discipline
        cp.author = self.author[1]
        cp.last_modified_by = self.author[1]
        cp.keywords = "Java; компьютерная графика; формулы; Word; LSTM"
        cp.comments = ""
        cp.revision = 1
        self.doc.save(path)
