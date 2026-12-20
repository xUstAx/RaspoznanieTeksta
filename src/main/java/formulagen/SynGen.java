package formulagen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Генератор компактного синтаксиса из AST — обратный ход к тексту.
 *
 * Записывает формулу теми же словами, что понимает {@link Parser}, поэтому
 * описание, собранное блоками, снова разбирается в ту же формулу:
 *   frac{-b pm sqrt{b^2 - 4ac}}{2a}
 * Те же функции превращают листья формулы в текст для полей блоков.
 */
public final class SynGen {

    /** Знак из AST → запись в синтаксисе (одиночные идут как есть). */
    private static final Map<String, String> OPS = Map.ofEntries(
            Map.entry("\u2212", "-"),            // минус
            Map.entry("\u22C5", "*"),            // ⋅
            Map.entry("\u00D7", "times"),        // ×
            Map.entry("\u2264", "le"),           // ≤
            Map.entry("\u2265", "ge"),           // ≥
            Map.entry("\u2260", "ne"),           // ≠
            Map.entry("\u2248", "approx"),       // ≈
            Map.entry("\u2261", "equiv"),        // ≡
            Map.entry("\u2192", "to"),           // →
            Map.entry("\u00B1", "pm"),           // ±
            Map.entry("\u2213", "mp"),           // ∓
            Map.entry("\u2202", "partial"),      // ∂
            Map.entry("\u2207", "nabla"),        // ∇
            Map.entry("\u2200", "forall"),       // ∀
            Map.entry("\u2203", "exists"),       // ∃
            Map.entry("\u2208", "in"),           // ∈
            Map.entry("\u2209", "notin"),        // ∉
            Map.entry("\u2282", "subset"),       // ⊂
            Map.entry("\u222A", "cup"),          // ∪
            Map.entry("\u2229", "cap"),          // ∩
            Map.entry("\u2205", "emptyset"),     // ∅
            Map.entry("\u221E", "infty"));       // ∞

    /** Большой оператор → имя в синтаксисе (у lim, max, min, sup, inf имя лежит в самом знаке). */
    private static final Map<String, String> BIG_OPS = Map.ofEntries(
            Map.entry("\u222B", "int"),      // ∫
            Map.entry("\u222C", "iint"),     // ∬
            Map.entry("\u222D", "iiint"),    // ∭
            Map.entry("\u222E", "oint"),     // ∮
            Map.entry("\u222F", "oiint"),    // ∯
            Map.entry("\u2230", "oiiint"),   // ∰
            Map.entry("\u2211", "sum"),      // ∑
            Map.entry("\u220F", "prod"),     // ∏
            Map.entry("\u2210", "coprod"),   // ∐
            Map.entry("\u222A", "bigcup"),   // ∪
            Map.entry("\u2229", "bigcap"));  // ∩

    /** Знаки, пишущиеся слитно со следующей буквой или числом в унарной позиции: «= -1», «±2». */
    private static final List<String> UNARY = List.of("\u2212", "+", "\u00B1", "\u2213");

    /** Формула (AST) → строка синтаксиса. */
    public static String toSyntax(Ast.Row formula) {
        return row(formula.items());
    }

    /** Лист формулы (число, буква, функция, знак) одним словом синтаксиса. */
    static String leaf(Ast node) {
        return node(node);
    }

    static boolean isLeaf(Ast node) {
        return node instanceof Ast.Num || node instanceof Ast.Ident
                || node instanceof Ast.Func || node instanceof Ast.Oper;
    }

    /** Последовательность элементов: буквы и цифры рядом пишутся слитно («4ac»), остальное — через пробел. */
    static String row(List<Ast> items) {
        List<Ast> flat = new ArrayList<>();
        flatten(items, flat);
        StringBuilder sb = new StringBuilder();
        Ast before = null; // элемент перед prev — им определяется, унарный ли знак в prev
        Ast prev = null;
        for (Ast item : flat) {
            String text = node(item);
            if (text.isEmpty()) continue;
            if (sb.length() > 0 && !glued(before, prev, item)) sb.append(' ');
            sb.append(text);
            before = prev;
            prev = item;
        }
        return sb.toString();
    }

    /** Дописывает лист к тексту поля блока: «4» + α → «4alpha», «x» + «+» → «x +». */
    static String appendLeaf(String text, Ast leaf) {
        String base = text.replaceAll("\\s+$", "");
        try {
            List<Ast> items = Parser.parse(base).items();
            if (items.isEmpty()) return node(leaf);
            int n = items.size();
            boolean leaves = items.stream().allMatch(SynGen::isLeaf);
            return leaves && glued(n >= 2 ? items.get(n - 2) : null, items.get(n - 1), leaf)
                    ? base + node(leaf) : base + " " + node(leaf);
        } catch (FormulaException e) {
            return base + " " + node(leaf);
        }
    }

    // --- генерация по узлам ---

    private static String node(Ast node) {
        if (node instanceof Ast.Row r) return row(r.items());
        if (node instanceof Ast.Num n) return n.text();
        if (node instanceof Ast.Ident id) return ident(id);
        if (node instanceof Ast.Func f) return f.name();
        if (node instanceof Ast.Oper op) return OPS.getOrDefault(op.unicode(), op.unicode());
        if (node instanceof Ast.Frac f) {
            return "frac{" + text(f.num()) + "}{" + text(f.den()) + "}";
        }
        if (node instanceof Ast.Sqrt s) return "sqrt{" + text(s.arg()) + "}";
        if (node instanceof Ast.Root r) return "root{" + text(r.index()) + "}{" + text(r.arg()) + "}";
        if (node instanceof Ast.Group g) {
            String inner = text(g.inner());
            return switch (g.open()) {
                case '|' -> "abs{" + inner + "}";
                case '\u2016' -> "norm{" + inner + "}";     // ‖x‖
                case '\u230A' -> "floor{" + inner + "}";    // ⌊x⌋
                case '\u2308' -> "ceil{" + inner + "}";     // ⌈x⌉
                default -> "" + g.open() + inner + g.close();
            };
        }
        if (node instanceof Ast.Matrix m) return matrix(m);
        if (node instanceof Ast.Script s) {
            Ast base = s.base();
            String head = base instanceof Ast.BigOp big ? bigOp(big) : node(base);
            return head + script(s.sub(), '_') + script(s.sup(), '^');
        }
        if (node instanceof Ast.BigOp b) return bigOp(b);
        if (node instanceof Ast.Accent a) return a.kind() + "{" + text(a.arg()) + "}";
        throw new IllegalStateException("Неизвестный узел AST: " + node.getClass());
    }

    /**
     * Матрица: pmatrix{a, b; c, d}. Клетка из нескольких элементов пишется как есть:
     * запятая и точка с запятой на верхнем уровне всегда разделяют клетки.
     */
    private static String matrix(Ast.Matrix m) {
        StringBuilder sb = new StringBuilder(Ast.matrixName(m.open(), m.close())).append('{');
        for (int r = 0; r < m.rows().size(); r++) {
            if (r > 0) sb.append("; ");
            List<Ast> row = m.rows().get(r);
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) sb.append(", ");
                sb.append(text(row.get(c)));
            }
        }
        return sb.append('}').toString();
    }

    /** Содержимое фигурных скобок: строка элементов или один узел. */
    private static String text(Ast node) {
        return node instanceof Ast.Row r ? row(r.items()) : node(node);
    }

    private static String script(Ast part, char before) {
        return part == null ? "" : before + "{" + text(part) + "}";
    }

    /** Условие снизу (_) у lim, max, min, sup, inf; у остальных больших операторов пределы сбоку (_ и ^). */
    private static String bigOp(Ast.BigOp b) {
        String name = b.under() ? b.unicode() : BIG_OPS.getOrDefault(b.unicode(), b.unicode());
        // без условия операция с условием снизу записывается с пустым индексом: одно «max» — уже имя функции
        boolean bare = b.under() && b.sub() == null;
        return name + (bare ? "_{}" : script(b.sub(), '_')) + script(b.sup(), '^');
    }

    /** Имя переменной: латинское или греческое как есть, иначе начертание («α»). */
    private static String ident(Ast.Ident id) {
        boolean plain = id.name().matches("[A-Za-z0-9]+") || Lexer.GREEK.containsKey(id.name());
        return plain ? id.name() : id.unicode();
    }

    /** Пишутся ли два листа слитно: «4ac», «x2», «-b», «sin(». */
    /** Пишутся ли элементы слитно (без пробела); before — элемент перед prev, если он был. */
    private static boolean glued(Ast before, Ast prev, Ast item) {
        if (prev instanceof Ast.Func && item instanceof Ast.Group g && g.open() == '(') return true;
        if (!isLeaf(prev) || !isLeaf(item)) return false;
        if (prev instanceof Ast.Num && item instanceof Ast.Ident) return true;
        if (prev instanceof Ast.Ident && item instanceof Ast.Num) return true;
        // знак слитен с последующим, только когда он унарный: в начале строки или после другого знака
        // («= -1»); бинарный пишется с пробелами («x - b»)
        return prev instanceof Ast.Oper op && UNARY.contains(op.unicode())
                && (item instanceof Ast.Ident || item instanceof Ast.Num)
                && (before == null || before instanceof Ast.Oper);
    }

    /** Раскрывает вложенные строки в один список элементов. */
    private static void flatten(List<Ast> items, List<Ast> out) {
        for (Ast item : items) {
            if (item instanceof Ast.Row r) flatten(r.items(), out);
            else out.add(item);
        }
    }

    private SynGen() {}
}
