package formulagen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// дерево формулы -> компактный синтаксис. этим же пользуются поля блоков: лист формулы
// превращается в слово и дописывается в текст поля
//
// пишет теми же словами что понимает Parser, поэтому запись собранная блоками снова
// разбирается в ту же формулу:
//   frac{-b pm sqrt{b^2 - 4ac}}{2a}
public final class SynGen {

    // знак → его имя в таблице знаков («≤» → le). сама таблица одна, она в
    // Lexer (слово → знак), а это она перевёрнутая. У бесконечности два имени,
    // oo и infty — остаётся подлиннее. нужно и для LaTeX
    static final Map<String, String> SIGN_WORDS = new HashMap<>();

    static {
        Lexer.SYMBOLS.forEach((word, sign) -> SIGN_WORDS.merge(sign, word, (a, b) -> a.length() >= b.length() ? a : b));
    }

    // большой оператор → имя (int, sum…); та же перевёрнутая таблица из Lexer
    static final Map<String, String> BIG_OPS = Lexer.BIGOPS.entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getValue, Map.Entry::getKey));

    // знаки, пишущиеся слитно со следующей буквой или числом в унарной позиции: «= -1», «±2»
    private static final List<String> UNARY = List.of("\u2212", "+", "\u00B1", "\u2213");

    // формула → строка синтаксиса
    public static String toSyntax(Ast.Row formula) {
        return row(formula.items());
    }

    // слово знака в записи: умножение точкой пишется «*», минус «-», «≤» это le; у кого имени нет — сам знак («<»)
    static String word(String sign) {
        return switch (sign) {
            case "\u2212" -> "-";
            case "\u22C5" -> "*";
            default -> SIGN_WORDS.getOrDefault(sign, sign);
        };
    }

    // лист формулы (число, буква, функция, знак) одним словом
    static String leaf(Ast node) {
        return node(node);
    }

    // число, буква, функция или знак — то что пишется в текстовое поле блока
    static boolean isLeaf(Ast node) {
        return node instanceof Ast.Num || node instanceof Ast.Ident
                || node instanceof Ast.Func || node instanceof Ast.Oper;
    }

    // элементы через пробел; буквы и цифры рядом пишутся слитно («4ac»)
    static String row(List<Ast> items) {
        StringBuilder sb = new StringBuilder();
        Ast before = null; // элемент перед prev — по нему видно унарный ли знак в prev
        Ast prev = null;
        for (Ast item : Ast.flatten(items)) {
            String text = node(item);
            if (text.isEmpty()) continue;
            if (sb.length() > 0 && !glued(before, prev, item)) sb.append(' ');
            sb.append(text);
            before = prev;
            prev = item;
        }
        return sb.toString();
    }

    // дописывает лист к тексту поля: «4» + α → «4alpha», «x» + «+» → «x +»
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

    private static String node(Ast node) {
        return switch (node) {
            case Ast.Row r -> row(r.items());
            case Ast.Num n -> n.text();
            case Ast.Ident id -> ident(id);
            case Ast.Func f -> f.name();
            case Ast.Oper op -> word(op.unicode());
            case Ast.Frac f -> "frac{" + text(f.num()) + "}{" + text(f.den()) + "}";
            case Ast.Sqrt s -> "sqrt{" + text(s.arg()) + "}";
            case Ast.Root r -> "root{" + text(r.index()) + "}{" + text(r.arg()) + "}";
            case Ast.Group g -> group(g);
            case Ast.Matrix m -> Ast.matrixName(m.open(), m.close()) + "{" + Ast.grid(m, "; ", ", ", SynGen::text) + "}";
            case Ast.Script s -> {
                // степень степени: без скобок второй ^ остался бы без основания — (x^{2})^{prime}
                boolean nested = s.base() instanceof Ast.Script;
                String head = s.base() instanceof Ast.BigOp big ? bigOp(big)
                        : nested ? "(" + node(s.base()) + ")" : node(s.base());
                yield head + script(s.sub(), '_') + script(s.sup(), '^');
            }
            case Ast.BigOp b -> bigOp(b);
            case Ast.Accent a -> a.kind() + "{" + text(a.arg()) + "}";
        };
    }

    // скобки: abs{x}, norm{x}, floor{x}, ceil{x}, остальные как пишутся
    private static String group(Ast.Group g) {
        String inner = text(g.inner());
        return switch (g.open()) {
            case '|' -> "abs{" + inner + "}";
            case '\u2016' -> "norm{" + inner + "}";
            case '\u230A' -> "floor{" + inner + "}";
            case '\u2308' -> "ceil{" + inner + "}";
            default -> "" + g.open() + inner + g.close();
        };
    }

    // содержимое фигурных скобок: строка элементов или один узел
    private static String text(Ast node) {
        return node instanceof Ast.Row r ? row(r.items()) : node(node);
    }

    private static String script(Ast part, char before) {
        return part == null ? "" : before + "{" + text(part) + "}";
    }

    // знак с пределами. У lim, max и подобных условие снизу; без условия пишется _{}: одно «max» — уже имя функции
    private static String bigOp(Ast.BigOp b) {
        String name = b.under() ? b.unicode() : BIG_OPS.getOrDefault(b.unicode(), b.unicode());
        boolean bare = b.under() && b.sub() == null;
        return name + (bare ? "_{}" : script(b.sub(), '_')) + script(b.sup(), '^');
    }

    // имя переменной: латинское или греческое по имени, иначе начертание («α»)
    private static String ident(Ast.Ident id) {
        boolean plain = id.name().matches("[A-Za-z0-9]+") || Lexer.GREEK.containsKey(id.name());
        return plain ? id.name() : id.unicode();
    }

    // пишутся ли элементы слитно (без пробела): «4ac», «x2», «-b», «sin(». before — элемент перед prev, если был
    private static boolean glued(Ast before, Ast prev, Ast item) {
        // факториал пишется слитно с тем что перед ним: «n!», «(x + 1)!»
        if (item instanceof Ast.Oper op && "!".equals(op.unicode())) return true;
        if (prev instanceof Ast.Func && item instanceof Ast.Group g && g.open() == '(') return true;
        if (!isLeaf(prev) || !isLeaf(item)) return false;
        if (prev instanceof Ast.Num && item instanceof Ast.Ident || prev instanceof Ast.Ident && item instanceof Ast.Num) return true;
        // знак слитен с последующим только когда он унарный: в начале строки или после другого знака
        // («= -1»); бинарный пишется с пробелами («x - b»)
        return prev instanceof Ast.Oper op && UNARY.contains(op.unicode())
                && (item instanceof Ast.Ident || item instanceof Ast.Num)
                && (before == null || before instanceof Ast.Oper);
    }

    private SynGen() {}
}
