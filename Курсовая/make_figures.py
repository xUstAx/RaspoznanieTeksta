"""Рисунки и формулы для пояснительной записки (matplotlib, без экрана).

Запуск: zcode-python -I make_figures.py
Результат — PNG в папке figures/ рядом с этим файлом. Снимки окна
(screen_*.png, ribbon_tiles.png) сюда снимает checks/FigWindow.java.
"""
import csv
import os
import sys

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib import font_manager, ft2font
from matplotlib.patches import FancyBboxPatch, FancyArrowPatch

HERE = os.path.dirname(os.path.abspath(__file__))
FIG = os.path.join(HERE, "figures")
METRICS = os.path.join(HERE, "nn_metrics")

CM = 1 / 2.54          # дюймов в сантиметре
WIDTH_IN = 16.5 * CM   # ширина рисунка = ширина текста на странице (поля 3 + 1,5 см)
DPI = 300

INK = "#1a1a1a"
LINE = "#555555"
FILL_IN = "#e9eff8"
FILL_PARSE = "#e7f3e8"
FILL_CORE = "#fff1c9"
FILL_OUT = "#f1e6f6"
BLUE = "#3574f0"
ORANGE = "#e07a1f"


def pick_font():
    """Шрифт с кириллицей для подписей (ближе всего к Times — STIX)."""
    for name in ("STIXGeneral", "DejaVu Serif", "DejaVu Sans"):
        try:
            path = font_manager.findfont(font_manager.FontProperties(family=name), fallback_to_default=False)
        except Exception:
            continue
        face = ft2font.FT2Font(path)
        if all(face.get_char_index(ord(ch)) for ch in "АБВгдёжщийъыьэюяЁΣ→"):
            return name
    return "DejaVu Sans"


FONT = pick_font()
plt.rcParams["font.family"] = FONT
plt.rcParams["mathtext.fontset"] = "stix"
plt.rcParams["axes.unicode_minus"] = False


def read_tsv(name):
    with open(os.path.join(METRICS, name), encoding="utf-8") as f:
        return list(csv.DictReader(f, delimiter="\t"))


# ---------------------------------------------------------------- схемы из блоков

class Boxes:
    """Схема из подписанных блоков и стрелок; проверяет, что текст помещается в блок."""

    def __init__(self, ymax):
        self.ymax = ymax
        self.fig = plt.figure(figsize=(WIDTH_IN, WIDTH_IN * ymax / 100.0))
        self.ax = self.fig.add_axes([0, 0, 1, 1])
        self.ax.set_xlim(0, 100)
        self.ax.set_ylim(0, ymax)
        self.ax.set_aspect("equal")
        self.ax.axis("off")
        self.items = []

    def box(self, x, y, w, h, text, fill, fontsize=9, bold=False):
        patch = FancyBboxPatch((x, y), w, h, boxstyle="round,pad=0,rounding_size=1.4",
                               fc=fill, ec=LINE, lw=0.8)
        self.ax.add_patch(patch)
        t = self.ax.text(x + w / 2, y + h / 2, text, ha="center", va="center",
                         fontsize=fontsize, color=INK, linespacing=1.3,
                         fontweight="bold" if bold else "normal")
        self.items.append((patch, t, fontsize))
        return t

    def arrow(self, p1, p2, both=False, style="-|>"):
        kind = "<|-|>" if both else style
        self.ax.add_patch(FancyArrowPatch(p1, p2, arrowstyle=kind, mutation_scale=9,
                                          lw=0.8, color=LINE, shrinkA=0, shrinkB=0))

    def finish(self, name):
        self.fig.canvas.draw()
        renderer = self.fig.canvas.get_renderer()
        problems = []
        for patch, text, size in self.items:
            # уменьшаем кегль, пока текст не влезет в блок
            for _ in range(6):
                tb = text.get_window_extent(renderer)
                pb = patch.get_window_extent(renderer)
                if tb.x0 >= pb.x0 + 4 and tb.x1 <= pb.x1 - 4 and tb.y0 >= pb.y0 + 2 and tb.y1 <= pb.y1 - 2:
                    break
                text.set_fontsize(text.get_fontsize() - 0.7)
            else:
                problems.append(text.get_text())
        path = os.path.join(FIG, name)
        self.fig.savefig(path, dpi=DPI, facecolor="white")
        plt.close(self.fig)
        if problems:
            raise RuntimeError("текст не поместился в блок: %r" % problems)
        return path


def arch_diagram():
    b = Boxes(50)
    # слева — три способа задать формулу
    b.box(1, 35, 19, 11, "Компактный\nсинтаксис", FILL_IN)
    b.box(1, 19.5, 19, 11, "Русский текст", FILL_IN)
    b.box(1, 2, 19, 13, "Блоки\n(панель\nсправа)", FILL_IN)
    # разбор
    b.box(25, 35, 23, 11, "Lexer, Parser\n(рекурсивный спуск)", FILL_PARSE)
    b.box(25, 15.5, 23, 18, "DictTagger,\nNnTagger (LSTM),\nAssembler", FILL_PARSE)
    b.box(25, 2, 23, 11, "Blocks.of,\nBlocks.formula", FILL_PARSE)
    # ядро
    b.box(53, 17, 21, 16, "Ast —\nдерево\nформулы", FILL_CORE, fontsize=9.5, bold=True)
    # выходы
    b.box(79, 35, 20, 11, "LatexGen →\nпредпросмотр, PNG\n(JLatexMath)", FILL_OUT)
    b.box(79, 19.5, 20, 11, "MathMlGen →\nWordBridge → Word", FILL_OUT)
    b.box(79, 2, 20, 13, "SynGen, RuGen →\nтекст описания", FILL_OUT)
    # стрелки
    b.arrow((20, 40.5), (25, 40.5))
    b.arrow((20, 25), (25, 25))
    b.arrow((20, 8.5), (25, 8.5), both=True)
    b.arrow((48, 40.5), (53, 29))
    b.arrow((48, 24.5), (53, 24.5))
    b.arrow((48, 8.5), (53, 19.5), both=True)
    b.arrow((74, 29), (79, 40.5))
    b.arrow((74, 25), (79, 25))
    b.arrow((74, 19.5), (79, 8.5), both=True)
    return b.finish("arch.png")


def nn_diagram():
    b = Boxes(44)
    words = ["дробь", "числите-\nль", "икс", "знамена-\nтель", "два"]
    tags = ["FRAC", "O", "VAR", "O", "NUM"]
    xs = [2.5, 22, 41.5, 61, 80.5]
    w = 17.5
    for x, word, tag in zip(xs, words, tags):
        b.box(x, 2, w, 8, word, FILL_IN, fontsize=9)
        b.box(x, 19, w, 8, "LSTM", FILL_PARSE, fontsize=9)
        b.box(x, 34, w, 8, tag, FILL_OUT, fontsize=9)
        b.arrow((x + w / 2, 10), (x + w / 2, 19))          # слово → ячейка
        b.arrow((x + w / 2, 27), (x + w / 2, 34))          # ячейка → роль
    for x in xs[:-1]:
        b.arrow((x + w, 23), (x + w + 2, 23), both=True)    # рекуррентные связи
    b.ax.text(50, 14.5, "вход: one-hot, 149 позиций", ha="center", va="center", fontsize=8, color=INK)
    b.ax.text(50, 31.5, "softmax: 19 ролей", ha="center", va="center", fontsize=8, color=INK)
    b.ax.text(50, 42, "64 ячейки, состояние передаётся слева направо", ha="center", va="center",
              fontsize=8, color=INK)
    return b.finish("nn_scheme.png")


# ---------------------------------------------------------------- графики по данным

def learning_curves():
    rows = read_tsv("nn_curve.tsv")
    first = [r for r in rows if r["epoch"] == "1"]
    seen = [int(r["seen"]) for r in first]
    seen[0] = 1 if seen[0] == 0 else seen[0]   # логарифмическая ось не любит ноль
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(WIDTH_IN, 6.2 * CM))
    f = float
    ax1.plot(seen, [f(r["train_loss"]) for r in first], color=BLUE, lw=1.6, label="обучающая выборка")
    ax1.plot(seen, [f(r["holdout_loss"]) for r in first], color=ORANGE, lw=1.6, ls="--", label="контрольная выборка")
    ax1.set_yscale("log")
    ax1.set_xlabel("Показано описаний за первую эпоху")
    ax1.set_ylabel("Кросс-энтропия на слово")
    ax1.grid(True, which="major", color="#dddddd", lw=0.6)
    ax1.legend(fontsize=8, frameon=False)
    ax1.set_title("а) ошибка", fontsize=9)
    ax2.plot(seen, [100 * f(r["train_word_acc"]) for r in first], color=BLUE, lw=1.6)
    ax2.plot(seen, [100 * f(r["holdout_word_acc"]) for r in first], color=ORANGE, lw=1.6, ls="--")
    ax2.set_ylim(0, 103)
    ax2.set_xlabel("Показано описаний за первую эпоху")
    ax2.set_ylabel("Верные роли слов, %")
    ax2.grid(True, color="#dddddd", lw=0.6)
    ax2.set_title("б) точность", fontsize=9)
    for ax in (ax1, ax2):
        ax.tick_params(labelsize=8)
        for s in ("top", "right"):
            ax.spines[s].set_visible(False)
    fig.tight_layout(pad=0.6)
    path = os.path.join(FIG, "learning_curve.png")
    fig.savefig(path, dpi=DPI, facecolor="white")
    plt.close(fig)
    return path


def class_distribution():
    rows = read_tsv("nn_class_counts.tsv")
    rows.sort(key=lambda r: int(r["count"]))
    fig, ax = plt.subplots(figsize=(WIDTH_IN, 8.2 * CM))
    names = [r["tag"] for r in rows]
    counts = [int(r["count"]) for r in rows]
    ax.barh(names, counts, color=BLUE, height=0.65)
    for i, (n, c) in enumerate(zip(names, counts)):
        ax.text(c + 90, i, str(c) if c else "0", va="center", fontsize=8, color=INK)
    ax.set_xlim(0, max(counts) * 1.12)
    ax.set_xlabel("Число слов с этой ролью в обучающей выборке (2000 описаний)")
    ax.tick_params(labelsize=8)
    ax.grid(True, axis="x", color="#dddddd", lw=0.6)
    for s in ("top", "right"):
        ax.spines[s].set_visible(False)
    fig.tight_layout(pad=0.6)
    path = os.path.join(FIG, "class_dist.png")
    fig.savefig(path, dpi=DPI, facecolor="white")
    plt.close(fig)
    return path


# ---------------------------------------------------------------- формулы

EQUATIONS = {
    # LSTM: вентили и состояние ячейки
    "eq_lstm_forget": r"$f_t=\sigma\left(W_f x_t+U_f h_{t-1}+b_f\right)$",
    "eq_lstm_input": r"$i_t=\sigma\left(W_i x_t+U_i h_{t-1}+b_i\right)$",
    "eq_lstm_candidate": r"$\tilde{C}_t=\tanh\left(W_C x_t+U_C h_{t-1}+b_C\right)$",
    "eq_lstm_cell": r"$C_t=f_t\odot C_{t-1}+i_t\odot\tilde{C}_t$",
    "eq_lstm_output": r"$h_t=o_t\odot\tanh\left(C_t\right),\quad o_t=\sigma\left(W_o x_t+U_o h_{t-1}+b_o\right)$",
    "eq_softmax": r"$p_{t,k}=\dfrac{\exp\left(z_{t,k}\right)}{\sum_{j=1}^{19}\exp\left(z_{t,j}\right)},\quad z_t=W_{\mathrm{out}}h_t+b_{\mathrm{out}}$",
    "eq_loss": r"$L=-\dfrac{1}{N}\sum_{t=1}^{N}\log p_{t,\,y_t}$",
}


def equations():
    paths = {}
    for name, tex in EQUATIONS.items():
        fig = plt.figure(figsize=(6.5, 1.2))
        fig.text(0, 0.5, tex, fontsize=14, color="black")
        path = os.path.join(FIG, name + ".png")
        fig.savefig(path, dpi=DPI, transparent=True, bbox_inches="tight", pad_inches=0.03)
        plt.close(fig)
        paths[name] = path
    return paths


def main():
    os.makedirs(FIG, exist_ok=True)
    made = [arch_diagram(), nn_diagram(), class_distribution(), learning_curves()]
    made += list(equations().values())
    print("font:", FONT)
    for p in made:
        print("ok", os.path.basename(p))
    return 0


if __name__ == "__main__":
    sys.exit(main())
