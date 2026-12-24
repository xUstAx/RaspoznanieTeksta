package formulagen;

import java.util.Map;
import java.util.stream.Collectors;

// дерево формулы -> LaTeX. по нему рисуется предпросмотр и значки ленты, тот же LaTeX
// уходит в PNG для Mathcad. дерево то же самое что идёт в Word, так что картинка и
// формула для Word всегда делаются из одного разбора
//
// имена знаков и операторов берутся из SynGen и Lexer, таблица знаков в проекте одна
public final class LatexGen {

    // греческий символ → имя команды. для «ε» подходят и epsilon и varepsilon — берём по алфавиту, чтоб не зависело от запуска
    private static final Map<String, String> GREEK_BY_GLYPH = Lexer.GREEK.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .collect(Collectors.toMap(Map.Entry::getValue, Map.Entry::getKey, (first, second) -> first));

    // формула (AST) → строка LaTeX
    public static String toLatex(Ast.Row formula) {
        return gen(formula);
    }

    private static String gen(Ast node) {
        return switch (node) {
            case Ast.Row r -> row(r);
            case Ast.Num n -> n.text().replaceAll("[^0-9.]", "");
            case Ast.Ident id -> ident(id);
            case Ast.Func f -> func(f.name());
            case Ast.Oper op -> op(op);
            case Ast.Frac f -> "\\frac{" + arg(f.num()) + "}{" + arg(f.den()) + "}";
            case Ast.Sqrt s -> "\\sqrt{" + arg(s.arg()) + "}";
            case Ast.Root r -> "\\sqrt[" + arg(r.index()) + "]{" + arg(r.arg()) + "}";
            case Ast.Group g -> group(g);
            case Ast.Matrix m -> matrix(m);
            // степень степени: {x^{2}}^{3} — без скобок TeX видит два верхних индекса подряд
            case Ast.Script s -> script(s.base() instanceof Ast.Script ? "{" + gen(s.base()) + "}" : gen(s.base()),
                    s.sub(), s.sup());
            case Ast.BigOp b -> script(command(b), b.sub(), b.sup());
            case Ast.Accent a -> "\\" + a.kind() + "{"
                    // у пустого поля значок стоит над пустым местом прежней ширины — иначе его почти не видно
                    + (Ast.isBlank(a.arg()) ? "\\hspace{0.8em}" : arg(a.arg())) + "}";
        };
    }

    // элементы строки через пробел: в математике LaTeX пробел не виден, но не даёт команде приклеиться к следующей букве (\notin y, а не \notiny)
    private static String row(Ast.Row row) {
        StringBuilder sb = new StringBuilder();
        for (Ast item : row.items()) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(gen(item));
        }
        return sb.toString();
    }

    // знак с индексами или пределами: a_{i}^{2}. производная штрихом — f^{\\prime}
    private static String script(String head, Ast sub, Ast sup) {
        StringBuilder sb = new StringBuilder(head);
        if (sub != null) sb.append("_{").append(arg(sub)).append('}');
        int primes = Ast.primes(sup);
        if (primes > 0) sb.append("^{").append("\\prime".repeat(primes)).append('}');
        else if (sup != null) sb.append("^{").append(arg(sup)).append('}');
        return sb.toString();
    }

    // знак: минус — просто «-», у знаков с именем в таблице (cdot, le, infty…) это \имя, остальные как есть
    private static String op(Ast.Oper op) {
        if ("\u2212".equals(op.unicode())) return "-";
        // штрих вне верхнего индекса всё равно поднимается: в TeX он бывает только индексом
        if ("\u2032".equals(op.unicode())) return "^{\\prime}";
        String word = SynGen.SIGN_WORDS.get(op.unicode());
        return word == null ? op.unicode() : "\\" + word;
    }

    // команда большого оператора. lim, max, min, sup, inf — условие снизу, у
    // них готовая команда. У остальных пределы сбоку (\nolimits), как в формуле
    // для Word. своих команд нет у ∯ и ∰ — они выводятся текстовым шрифтом
    private static String command(Ast.BigOp b) {
        String name = b.unicode();
        if (b.under()) {
            return "lim".equals(name) || Lexer.FUNCS.containsKey(name) && !"mod".equals(name)
                    ? "\\" + name : "\\mathrm{" + text(name) + "}";
        }
        String word = SynGen.BIG_OPS.get(name);
        return word == null || word.startsWith("oii") ? "\\text{" + text(name) + "}" : "\\" + word + "\\nolimits";
    }

    // матрица: \begin{pmatrix} a & b \\ c & d \end{pmatrix}
    private static String matrix(Ast.Matrix m) {
        String body = Ast.grid(m, " \\\\ ", " & ", LatexGen::arg);
        // система и совокупность: одна скобка слева на всю высоту, строки прижаты влево.
        // \right. — пустой ограничитель, скобки справа нет
        if (m.close() == 0 && m.open() != 0) {
            return "\\left" + fence(m.open()) + " \\begin{array}{l}" + body + "\\end{array} \\right.";
        }
        String env = Ast.matrixName(m.open(), m.close());
        return "\\begin{" + env + "}" + body + "\\end{" + env + "}";
    }

    // скобки: \left( … \right)
    private static String group(Ast.Group g) {
        // после команды из букв — пробел, иначе она приклеивается к следующей букве (\lfloorx)
        String open = fence(g.open());
        String close = fence(g.close());
        return "\\left" + open + (letterCommand(open) ? " " : "") + arg(g.inner()) + "\\right" + close;
    }

    // аргумент конструкции: пустой пропуск заменяется тонким пробелом — иначе конструкцию не видно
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
        return Lexer.FUNCS.containsKey(name) ? "\\" + name : "\\mathrm{" + text(name) + "}";
    }

    // скобка-ограничитель: { это \lbrace, ⌊ это \lfloor; остальных касаемся как есть
    private static String fence(char c) {
        return switch (c) {
            case '{' -> "\\lbrace";
            case '}' -> "\\rbrace";
            case '\u2016' -> "\\|";
            case '\u230A' -> "\\lfloor";
            case '\u230B' -> "\\rfloor";
            case '\u2308' -> "\\lceil";
            case '\u2309' -> "\\rceil";
            default -> String.valueOf(c);
        };
    }

    // команда, имя которой из букв (\lfloor, \lceil): за ней нужен пробел перед буквой
    private static boolean letterCommand(String fence) {
        return fence.startsWith("\\") && Character.isLetter(fence.charAt(fence.length() - 1));
    }

    // экранирует спецсимволы LaTeX внутри \text{…}
    private static String text(String s) {
        return s.replaceAll("([\\\\{}$%#&_])", "\\\\$1");
    }

    private LatexGen() {}
}
