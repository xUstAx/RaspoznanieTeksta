package formulagen;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

// круговой обход: одна и та же формула должна пережить перевод в текст
// (русский и синтаксис) и обратно, а также превращение в блоки и обратно.
// Формулы сравниваются в каноническом виде — через модель блоков
class RoundTripTest {

    // формулы в компактном синтаксисе
    static final List<String> FORMULAS = List.of(
            "x + 1", "frac{-b pm sqrt{b^2 - 4ac}}{2a}", "frac{frac{a}{b}}{c}", "frac{a}{frac{b}{c}}",
            "root{3}{x}", "root{n+1}{x^2}", "(x+1)^2", "x_1^2", "x_{i+1}", "a^{n+1}", "sqrt{frac{a}{b}}",
            "int_0^1 x^2 dx", "int x^2 dx", "sum_{i=1}^{n} i^2", "sum x", "prod_{k=1}^{n} k",
            "lim_{x to 0} sin(x)/x", "lim_{x to infty} (1 + 1/n)^n = e", "abs{x+y}", "[a+b]", "{x}",
            "bar{x}", "vec{a}", "hat{y}", "tilde{z}", "alpha + beta + Gamma", "sin(x) + cos(x)^2",
            "e^{-x^2}", "x le 1", "x >= 2", "x ne 0", "x approx 3", "x to infty", "x in A", "a times b",
            "a cdot b", "x^2 + 2x + 1", "frac{x^2+1}{x-1} + sqrt{x}", "(sqrt{x} + 1)^2", "frac{sqrt{x}}{x}",
            "x_{i,j}", "lim_{n to infty} frac{1}{n}", "int_0^{infty} e^{-x} dx", "frac{}{}", "sqrt{}",
            "root{}{}", "int_{}^{} x", "x^{}", "frac{a}{b} + frac{c}{d}", "sum_{k=0}^{infty} x^k/k",
            "(x + 1)(x - 1)", "oint_C F ds", "iint_D f dA", "1 + 2 + 3", "3.14 r^2", "frac{d}{dx}", "f(x)",
            "abs{-x}", "frac{1}{2} + frac{1}{3}", "2^{2^{2}}", "x_1 + x_2 + x_3", "a_{n}^{2}",
            "Omega + omega", "epsilon + varepsilon", "frac{lim_{x to 0} x}{2}", "frac{int_0^1 x dx + 1}{2}",
            "lim_{x to 0} lim_{y to 0} x + y", "frac{a}{b} cdot frac{c}{d}", "x^{frac{1}{2}}", "x_{a+1}",
            "sqrt{x^2 + y^2}", "frac{x}{y}^{2}", "sqrt{x}^{2}", "sin(x)^2", "frac{sin(x)}{cos(x)}",
            "sum_{n=1}^{N} frac{1}{n}", "prod x", "lim x", "int_{a}^{b} f(x) dx", "100 a + 20 b + 7",
            "x_{1}^{2} + y_{2}", "(a + b)^{n+1}", "frac{1}{x + frac{1}{y}}", "bar{x + y}", "vec{frac{a}{b}}",
            "abs{frac{a}{b}}", "[x](y)", "x < 1", "x > 1", "2(x + 1)", "sin x + cos y", "ln(x) + log(y) + exp(z)",
            "frac{x^2}{2} + frac{y^2}{3} = 1", "int_{-infty}^{infty} e^{-x^2/2} dx",
            // скобки-ограничители и значки над буквой
            "norm{x}", "floor{x+1}", "ceil{y}", "norm{vec{a}}", "floor{frac{a}{b}}",
            "dot{x}", "ddot{a}", "dddot{b}", "acute{a}", "grave{a}", "check{a}", "breve{a}", "dot{frac{a}{b}}",
            "ddot{}", "breve{}",
            // крупные операторы и операции с условием снизу
            "iiint_V f dv", "oiint_S f ds", "oiiint_{}^{} f", "coprod_{i=1}^{n} A_i", "bigcup_{i=1}^{n} A_i",
            "bigcap_i A_i", "max_{x to 0} f(x)", "min_{x in [a, b]} f(x)", "sup_{n} x_n", "inf_{} f(x)",
            "max", "lim", "lim_{x to 0} max_{y} frac{sin(x)}{y}",
            // функция с основанием
            "log_2(x)", "log_{a+b}(x + 1)", "tan(x) + exp(y) + ln(z)", "sin()",
            // матрицы
            "pmatrix{a, b; c, d}", "vmatrix{1, 2; 3, 4}", "bmatrix{, ; , }", "matrix{x, y}",
            "pmatrix{a, b, c; d, e, f; g, h, i}", "pmatrix{frac{}{}, x^2; sqrt{y}, int_0^1 f dx}",
            "pmatrix{a + b; c}", "Bmatrix{x; y}", "A pmatrix{a, b; c, d} + 1", "frac{pmatrix{a, b; c, d}}{2}",
            "vmatrix{norm{x}, floor{y}; ceil{z}, dot{w}}",
            // пустое основание — пустые скобки
            "()_{i}", "()^{2}", "()_{i}^{2}",
            // факториал
            "n!", "(x+1)!", "frac{n!}{k!}", "x^2!", "a ne b!", "5!",
            // производная штрихом
            "f'(x)", "f''(x)", "x^{prime}", "x_1'", "f(x)'", "sin'(x) + y'''", "x^2'", "(x^2)'",
            // системы уравнений и совокупности
            "cases{x + y = 3; x - y = 1}", "bcases{x = 1; y = 2}", "cases{frac{a}{b} = 1; sqrt{x} = 2}",
            "A cases{x; y} + 1", "frac{cases{x; y}}{2}", "cases{}", "cases{, ; , }");

    private static Ast.Row ru(String text) {
        RuEngine engine = new RuEngine();
        engine.setUseNn(false);
        return engine.parse(text);
    }

    // канонический вид формулы: через блоки и обратно
    static Ast.Row canon(Ast.Row formula) {
        return Blocks.formula(Blocks.of(formula));
    }

    @Test
    void формулы_проходят_круг_через_русский_текст() {
        List<String> broken = new ArrayList<>();
        for (String syntax : FORMULAS) {
            Ast.Row original = canon(Parser.parse(syntax));
            String russian = RuGen.toRussian(original);
            try {
                Ast.Row parsed = canon(ru(russian));
                if (!original.equals(parsed)) {
                    broken.add(syntax + "\n      текст: «" + russian + "»\n      было:  " + original
                            + "\n      стало: " + parsed);
                }
            } catch (RuntimeException e) {
                broken.add(syntax + "\n      текст: «" + russian + "»\n      ОШИБКА: " + e.getMessage());
            }
        }
        assertEquals(List.of(), broken);
    }

    @Test
    void формулы_проходят_круг_через_синтаксис() {
        List<String> broken = new ArrayList<>();
        for (String syntax : FORMULAS) {
            Ast.Row original = canon(Parser.parse(syntax));
            String text = SynGen.toSyntax(original);
            try {
                if (!original.equals(canon(Parser.parse(text)))) {
                    broken.add(syntax + "  →  «" + text + "»");
                }
            } catch (RuntimeException e) {
                broken.add(syntax + "  →  «" + text + "»  →  ОШИБКА: " + e.getMessage());
            }
        }
        assertEquals(List.of(), broken);
    }

    // блоки без потерь: формула → блоки → формула → блоки → формула даёт одно и то же
    @Test
    void блоки_не_теряют_формулу() {
        List<String> broken = new ArrayList<>();
        for (String syntax : FORMULAS) {
            Ast.Row first = canon(Parser.parse(syntax));
            Ast.Row second = canon(Blocks.formula(Blocks.of(first)));
            if (!first.equals(second)) broken.add(syntax);
        }
        assertEquals(List.of(), broken);
    }

    // случайные формулы: 2000 деревьев разного устройства проходят тот же круг
    @Test
    void случайные_формулы_проходят_круг() {
        Random random = new Random(20261213L);
        List<String> broken = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            Ast.Row original = canon(new Ast.Row(List.of(randomNode(random, 3))));
            String russian = RuGen.toRussian(original);
            String syntax = SynGen.toSyntax(original);
            try {
                Ast.Row parsed = canon(ru(russian));
                if (!original.equals(parsed)) {
                    broken.add(syntax + "\n      текст: «" + russian + "»\n      было:  " + original
                            + "\n      стало: " + parsed);
                }
                Ast.Row resyntax = canon(Blocks.formula(Blocks.of(Parser.parse(syntax))));
                if (!original.equals(resyntax)) {
                    broken.add(syntax + "\n      синтаксис: «" + syntax + "»\n      было:  " + original
                            + "\n      стало: " + resyntax);
                }
            } catch (RuntimeException e) {
                broken.add(syntax + "\n      текст: «" + russian + "»\n      ОШИБКА: " + e.getMessage());
            }
            if (broken.size() >= 8) break;
        }
        assertEquals(List.of(), broken);
    }

    // --- генератор случайных формул (только канонические формы) ---

    private static final String[] OPS = {"+", "-", "=", "le", "ge", "ne", "approx", "to", "times", "cdot", "pm"};
    private static final String[] LEAVES = {"x", "y", "a", "b", "n", "k", "2", "3", "5", "0", "1", "alpha", "pi",
            "Gamma", "infty", "sin", "ln", "e"};
    private static final String[] SIGNS = {"\u222B", "\u222C", "\u222D", "\u222E", "\u222F", "\u2230",
            "\u2211", "\u220F", "\u2210", "\u222A", "\u2229"};
    private static final String[] ACCENTS = {"bar", "vec", "hat", "tilde", "dot", "ddot", "dddot",
            "acute", "grave", "check", "breve"};
    private static final char[][] FENCES = {{'|', '|'}, {'[', ']'}, {'\u2016', '\u2016'}, {'\u230A', '\u230B'}, {'\u2308', '\u2309'}};
    private static final String[] UNDER = {"lim", "max", "min", "sup", "inf"};
    private static final String[] CALLS = {"sin", "cos", "tan", "exp", "ln", "log"};

    private static Ast leaf(Random random) {
        return Parser.parse(LEAVES[random.nextInt(LEAVES.length)]).items().get(0);
    }

    private static Ast op(Random random) {
        return Parser.parse(OPS[random.nextInt(OPS.length)]).items().get(0);
    }

    // случайный узел глубины не больше depth (им же пользуются проверки перестановки блоков)
    static Ast randomNode(Random random, int depth) {
        if (depth <= 0 || random.nextInt(4) == 0) return leaf(random);
        Ast a = randomArg(random);
        Ast b = randomArg(random);
        return switch (random.nextInt(15)) {
            case 0 -> new Ast.Frac(a, b);
            case 1 -> random.nextBoolean() ? new Ast.Sqrt(a) : new Ast.Root(a, b);
            case 2 -> new Ast.Script(a, null, b);                    // a^{b}
            case 3 -> new Ast.Script(a, b, null);                    // a_{b}
            case 4 -> new Ast.Script(a, a, b);                       // a_{a}^{b}
            case 5 -> {                                             // |a|, [a], ‖a‖, ⌊a⌋, ⌈a⌉
                char[] fence = FENCES[random.nextInt(FENCES.length)];
                yield new Ast.Group(fence[0], a, fence[1]);
            }
            case 6 -> new Ast.Accent(ACCENTS[random.nextInt(ACCENTS.length)], a);
            case 7 -> {                                             // sin(a), log₂(a)
                Ast name = new Ast.Func(CALLS[random.nextInt(CALLS.length)]);
                Ast head = random.nextInt(3) == 0 ? new Ast.Script(name, leaf(random), null) : name;
                yield new Ast.Row(new ArrayList<>(List.of(head, new Ast.Group('(', a, ')'))));
            }
            case 8 -> bigOp(random, a, b);                           // ∫ₐᵇ … , ∑, ∐, ∪
            case 9 -> randomMatrix(random);                          // матрица, определитель
            case 10 -> {                                             // max, lim: условие снизу и выражение
                Ast cond = random.nextInt(4) == 0 ? null : randomArg(random);
                yield new Ast.Row(new ArrayList<>(List.of(
                        new Ast.BigOp(UNDER[random.nextInt(UNDER.length)], cond, null, true), randomNode(random, 1))));
            }
            default -> new Ast.Row(new ArrayList<>(List.of(
                    randomNode(random, depth - 1), op(random), randomNode(random, depth - 1))));
        };
    }

    // матрица 1–2 × 1–3 с пустыми и непустыми клетками в любых скобках или без них
    private static Ast.Matrix randomMatrix(Random random) {
        List<List<Ast>> table = new ArrayList<>();
        for (int r = 1 + random.nextInt(2); r > 0; r--) {
            List<Ast> line = new ArrayList<>();
            for (int c = 1 + random.nextInt(3); c > 0; c--) {
                line.add(random.nextInt(4) == 0 ? new Ast.Row(List.of()) : randomArg(random));
            }
            table.add(line);
        }
        char open = switch (random.nextInt(5)) {
            case 1 -> '[';
            case 2 -> '{';
            case 3 -> '|';
            case 4 -> 0;
            default -> '(';
        };
        return Ast.matrix(table, open, switch (open) {
            case '[' -> ']';
            case '{' -> '}';
            case 0 -> (char) 0;
            default -> open;
        });
    }

    // большой оператор с пределами и выражением
    private static Ast bigOp(Random random, Ast a, Ast b) {
        Ast sign = new Ast.BigOp(SIGNS[random.nextInt(SIGNS.length)], null, null, false);
        Ast lower = random.nextInt(3) == 0 ? null : a;
        Ast upper = random.nextInt(3) == 0 ? null : b;
        Ast head = lower == null && upper == null ? sign : new Ast.Script(sign, lower, upper);
        return new Ast.Row(new ArrayList<>(List.of(head, randomNode(random, 1), op(random), randomNode(random, 1))));
    }

    // аргумент конструкции: лист, несколько элементов или группа в скобках
    private static Ast randomArg(Random random) {
        return switch (random.nextInt(3)) {
            case 0 -> leaf(random);
            case 1 -> new Ast.Group('(', new Ast.Row(new ArrayList<>(List.of(leaf(random), op(random), leaf(random)))), ')');
            default -> new Ast.Row(new ArrayList<>(List.of(leaf(random), op(random))));
        };
    }
}
