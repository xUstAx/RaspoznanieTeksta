package formulagen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Генератор LaTeX из AST формулы — вход для рисованного предпросмотра.
 *
 * Обходит то же дерево, что и {@link MathMlGen}, поэтому картинка слева и
 * формула для Word строятся из одного разбора. Пустые аргументы (шаблоны
 * вроде frac{}{}) заменяются тонким пробелом, чтобы конструкция была видна.
 */
public final class LatexGen {

    /** Знак операции из AST → запись в LaTeX (чего нет в таблице, выводится как есть). */
    private static final Map<String, String> OPS = Map.ofEntries(
            Map.entry("\u2212", "-"),             // минус
            Map.entry("\u00D7", "\\times"),       // ×
            Map.entry("\u22C5", "\\cdot"),        // ⋅
            Map.entry("\u2264", "\\le"),          // ≤
            Map.entry("\u2265", "\\ge"),          // ≥
            Map.entry("\u2260", "\\ne"),          // ≠
            Map.entry("\u2248", "\\approx"),      // ≈
            Map.entry("\u2261", "\\equiv"),       // ≡
            Map.entry("\u2192", "\\to"),          // →
            Map.entry("\u00B1", "\\pm"),          // ±
            Map.entry("\u2213", "\\mp"),          // ∓
            Map.entry("\u2202", "\\partial"),     // ∂
            Map.entry("\u2207", "\\nabla"),       // ∇
            Map.entry("\u2200", "\\forall"),      // ∀
            Map.entry("\u2203", "\\exists"),      // ∃
            Map.entry("\u2208", "\\in"),          // ∈
            Map.entry("\u2209", "\\notin"),       // ∉
            Map.entry("\u2282", "\\subset"),      // ⊂
            Map.entry("\u222A", "\\cup"),         // ∪
            Map.entry("\u2229", "\\cap"),         // ∩
            Map.entry("\u2205", "\\emptyset"),    // ∅
            Map.entry("\u221E", "\\infty"));      // ∞

    /** Большой оператор: знак из AST → команда LaTeX (с \nolimits — пределы сбоку, как в формуле для Word). */
    private static final Map<String, String> BIG_OPS = Map.ofEntries(
            Map.entry("\u222B", "\\int\\nolimits"),      // ∫
            Map.entry("\u222C", "\\iint\\nolimits"),     // ∬
            Map.entry("\u222D", "\\iiint\\nolimits"),    // ∭
            Map.entry("\u222E", "\\oint\\nolimits"),     // ∮
            Map.entry("\u222F", "\\text{\u222F}"),       // ∯ (своей команды нет — символ текстовым шрифтом)
            Map.entry("\u2230", "\\text{\u2230}"),       // ∰
            Map.entry("\u2211", "\\sum\\nolimits"),      // ∑
            Map.entry("\u220F", "\\prod\\nolimits"),     // ∏
            Map.entry("\u2210", "\\coprod\\nolimits"),   // ∐
            Map.entry("\u222A", "\\bigcup\\nolimits"),   // ∪
            Map.entry("\u2229", "\\bigcap\\nolimits"));  // ∩

    /** Скобка-ограничитель → команда LaTeX (чего нет в таблице, выводится как есть). */
    private static final Map<Character, String> FENCES = Map.of(
            '{', "\\lbrace", '}', "\\rbrace",
            '\u2016', "\\|",        // ‖
            '\u230A', "\\lfloor",   // ⌊
            '\u230B', "\\rfloor",   // ⌋
            '\u2308', "\\lceil",    // ⌈
            '\u2309', "\\rceil");   // ⌉

    /** Функции, у которых в LaTeX есть готовая команда (прямое начертание). */
    private static final List<String> LATEX_FUNCS = List.of(
            "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan",
            "sinh", "cosh", "tanh", "ln", "log", "lg", "exp", "max", "min", "sup", "inf",
            "det", "gcd", "deg");

    /** Греческий символ → имя команды LaTeX (для букв, заданных самим символом). */
    private static final Map<String, String> GREEK_BY_GLYPH = new HashMap<>();

    static {
        for (Map.Entry<String, String> e : Lexer.GREEK.entrySet()) {
            GREEK_BY_GLYPH.putIfAbsent(e.getValue(), e.getKey());
        }
    }

    /** Формула (AST) → строка LaTeX. */
    public static String toLatex(Ast.Row formula) {
        return gen(formula);
    }

    private static String gen(Ast node) {
        if (node instanceof Ast.Row r) return genRow(r);
        if (node instanceof Ast.Num n) return n.text().replaceAll("[^0-9.]", "");
        if (node instanceof Ast.Ident id) return ident(id);
        if (node instanceof Ast.Func f) return func(f.name());
        if (node instanceof Ast.Oper op) return OPS.getOrDefault(op.unicode(), op.unicode());
        if (node instanceof Ast.Frac f) {
            return "\\frac{" + arg(f.num()) + "}{" + arg(f.den()) + "}";
        }
        if (node instanceof Ast.Sqrt s) return "\\sqrt{" + arg(s.arg()) + "}";
        if (node instanceof Ast.Root r) return "\\sqrt[" + arg(r.index()) + "]{" + arg(r.arg()) + "}";
        if (node instanceof Ast.Group g) {
            // после команды из букв — пробел, иначе она приклеивается к следующей букве (\lfloorx)
            String open = fence(g.open());
            return "\\left" + open + (letterCommand(open) ? " " : "")
                    + arg(g.inner()) + "\\right" + fence(g.close());
        }
        if (node instanceof Ast.Matrix m) return genMatrix(m);
        if (node instanceof Ast.Script s) return genScript(s);
        if (node instanceof Ast.BigOp b) return genBigOp(b);
        if (node instanceof Ast.Accent a) {
            // у пустого поля значок стоит над пустым местом прежней ширины — иначе его почти не видно
            String inner = Ast.isBlank(a.arg()) ? "\\hspace{0.8em}" : arg(a.arg());
            return "\\" + a.kind() + "{" + inner + "}";
        }
        throw new IllegalStateException("Неизвестный узел AST: " + node.getClass());
    }

    /** Части строки разделяются пробелом: в математике LaTeX он не виден, но не даёт команде приклеиться к следующей букве (\notin y, а не \notiny). */
    private static String genRow(Ast.Row row) {
        StringBuilder sb = new StringBuilder();
        for (Ast item : row.items()) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(gen(item));
        }
        return sb.toString();
    }

    private static String genScript(Ast.Script s) {
        StringBuilder sb = new StringBuilder(gen(s.base()));
        if (s.sub() != null) sb.append("_{").append(arg(s.sub())).append('}');
        if (s.sup() != null) sb.append("^{").append(arg(s.sup())).append('}');
        return sb.toString();
    }

    private static String genBigOp(Ast.BigOp b) {
        String cmd;
        if (b.under()) {
            // lim, max, min, sup, inf: условие снизу
            cmd = "lim".equals(b.unicode()) || LATEX_FUNCS.contains(b.unicode())
                    ? "\\" + b.unicode() : "\\mathrm{" + text(b.unicode()) + "}";
        } else {
            // пределы сбоку, как в формуле для Word
            cmd = BIG_OPS.getOrDefault(b.unicode(), "\\text{" + text(b.unicode()) + "}");
        }
        StringBuilder sb = new StringBuilder(cmd);
        if (b.sub() != null) sb.append("_{").append(arg(b.sub())).append('}');
        if (b.sup() != null) sb.append("^{").append(arg(b.sup())).append('}');
        return sb.toString();
    }

    /** Матрица: \begin{pmatrix} a & b \\ c & d \end{pmatrix} (имя окружения — по скобкам). */
    private static String genMatrix(Ast.Matrix m) {
        StringBuilder sb = new StringBuilder("\\begin{").append(Ast.matrixName(m.open(), m.close())).append('}');
        String sep = "";
        for (List<Ast> row : m.rows()) {
            sb.append(sep);
            String cellSep = "";
            for (Ast cell : row) {
                sb.append(cellSep).append(arg(cell));
                cellSep = " & ";
            }
            sep = " \\\\ ";
        }
        return sb.append("\\end{").append(Ast.matrixName(m.open(), m.close())).append('}').toString();
    }

    /** Аргумент конструкции: пустой пропуск заменяется тонким пробелом. */
    private static String arg(Ast node) {
        String s = gen(node);
        return s.isBlank() ? "\\," : s;
    }

    private static String ident(Ast.Ident id) {
        String name = id.name();
        if (name.isEmpty()) return "";
        if (name.length() == 1 && name.charAt(0) < 128) {
            return Character.isLetterOrDigit(name.charAt(0)) ? name : "\\text{" + text(name) + "}";
        }
        // греческая буква задана именем (alpha) либо самим символом (α)
        String greek = Lexer.GREEK.containsKey(name) ? name : GREEK_BY_GLYPH.get(name);
        if (greek == null) return "\\text{" + text(name) + "}";
        // у JLatexMath глиф \Omega пустой — этот символ выводим текстовым шрифтом
        return "Omega".equals(greek) ? "\\text{\u03A9}" : "\\" + greek;
    }

    private static String func(String name) {
        if (name.isEmpty()) return "";
        if ("mod".equals(name)) return "\\bmod";
        return LATEX_FUNCS.contains(name) ? "\\" + name : "\\mathrm{" + text(name) + "}";
    }

    private static String fence(char c) {
        return FENCES.getOrDefault(c, String.valueOf(c));
    }

    /** Команда, имя которой состоит из букв (\lfloor, \lceil): за ней нужен пробел перед буквой. */
    private static boolean letterCommand(String fence) {
        return fence.startsWith("\\") && Character.isLetter(fence.charAt(fence.length() - 1));
    }

    /** Экранирует спецсимволы LaTeX внутри \text{…}. */
    private static String text(String s) {
        return s.replaceAll("([\\\\{}$%#&_])", "\\\\$1");
    }

    private LatexGen() {}
}
