package formulagen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// дерево формулы -> русское описание. обратный ход к тексту: формула собралась из
// блоков и её надо записать словами
//
// пишет теми же словами что понимает Assembler, поэтому описание снова разбирается
// в ту же формулу:
//   «дробь числитель минус бэ плюс минус корень из (бэ в квадрате минус четыре а це) знаменатель два а»
// скобки ставятся там где без них конструкция захватила бы лишнее
public final class RuGen {

    // числа словами; остальные — цифрами
    private static final String[] NUMBERS = {"ноль", "один", "два", "три", "четыре", "пять", "шесть",
            "семь", "восемь", "девять", "десять", "одиннадцать", "двенадцать", "тринадцать",
            "четырнадцать", "пятнадцать", "шестнадцать", "семнадцать", "восемнадцать",
            "девятнадцать", "двадцать", "тридцать", "сорок", "пятьдесят", "шестьдесят",
            "семьдесят", "восемьдесят", "девяносто", "сто"};

    // числа в родительном падеже: «от нуля до единицы»
    private static final String[] GENITIVE = {"нуля", "единицы", "двух", "трех", "четырех", "пяти",
            "шести", "семи", "восьми", "девяти", "десяти"};

    // числа в дательном падеже: «стремится к нулю»
    private static final String[] DATIVE = {"нулю", "единице", "двум", "трем", "четырем", "пяти",
            "шести", "семи", "восьми", "девяти", "десяти"};

    // буква -> русское название. это те же слова что в словаре RuWords с ролью VAR,
    // только «экспонента» (e) буквой не считается
    private static final Map<String, String> LETTERS = RuWords.DICT.entrySet().stream()
            .filter(e -> e.getValue().tag() == RuWords.Tag.VAR && !"e".equals(e.getValue().payload()))
            .collect(Collectors.toMap(e -> e.getValue().payload(), Map.Entry::getKey));

    // знак → русское слово; чего нет в таблице, пишется самим знаком
    private static final Map<String, String> OPS = Map.of(
            "+", "плюс", "\u2212", "минус", "=", "равно", "\u22C5", "умножить", "\u221E", "бесконечность",
            "!", "факториал");

    // функция → русское название; остальные функции — латинским именем
    private static final Map<String, String> FUNCS = Map.ofEntries(
            Map.entry("sin", "синус"), Map.entry("cos", "косинус"), Map.entry("tan", "тангенс"),
            Map.entry("cot", "котангенс"), Map.entry("sinh", "синх"), Map.entry("cosh", "косх"),
            Map.entry("ln", "логарифм"), Map.entry("log", "лог"));

    // вид акцента → слова после аргумента
    private static final Map<String, String> ACCENTS = Map.ofEntries(
            Map.entry("bar", " с чертой"), Map.entry("vec", " с вектором"),
            Map.entry("hat", " с шляпкой"), Map.entry("tilde", " с тильдой"),
            Map.entry("dot", " с точкой"), Map.entry("ddot", " с двумя точками"),
            Map.entry("dddot", " с тремя точками"), Map.entry("acute", " с ударением"),
            Map.entry("grave", " с грависом"), Map.entry("check", " с галочкой"),
            Map.entry("breve", " с бревисом"));

    // операция с условием снизу → русское слово
    private static final Map<String, String> LIMS = Map.of(
            "lim", "предел", "max", "максимум", "min", "минимум", "sup", "супремум", "inf", "инфимум");

    // большие операторы, у которых нижний предел может быть видом «по эн от один»: суммы, произведения, объединения
    private static final List<String> SUM_LIKE = List.of("\u2211", "\u220F", "\u2210", "\u222A", "\u2229");

    // формула → русское описание; пустые слоты не оставляют лишних пробелов
    public static String toRussian(Ast.Row formula) {
        return new RuGen().row(formula.items()).replaceAll("\\s+", " ").trim();
    }

    // --- последовательности и аргументы ---

    // элементы через пробел; где нужно — со скобками-ограничителями
    private String row(List<Ast> items) {
        List<Ast> flat = Ast.flatten(items);
        List<String> parts = new ArrayList<>();
        int n = flat.size();
        for (int k = 0; k < n; k++) {
            Ast item = flat.get(k);
            // функция со скобками — одно целое: «синус от (икс плюс один)»
            if (item instanceof Ast.Func f && k + 1 < n && isParens(flat.get(k + 1))) {
                add(parts, FUNCS.getOrDefault(f.name(), f.name()) + " от ("
                        + arg(((Ast.Group) flat.get(k + 1)).inner()) + ")");
                k++;
                continue;
            }
            if (isBigOp(item)) { // большой оператор забирает остаток: «интеграл от A до B выражение»
                add(parts, bigOp(item, flat.subList(k + 1, n)));
                break;
            }
            String text = node(item);
            // скобки вокруг одной конструкции сборщик отбрасывает — они только ограничивают
            Ast prev = k > 0 ? flat.get(k - 1) : null;
            if ((consumesRest(item) || item instanceof Ast.Matrix) && k < n - 1
                    || stealsBase(item) && prev != null && SynGen.isLeaf(prev)) {
                // матрицу тоже ограничиваем: иначе клетки поглотили бы остаток фразы
                text = "(" + text + ")";
            }
            add(parts, text);
        }
        return String.join(" ", parts);
    }

    // степень с одиночным основанием: без скобок основанием стало бы всё последнее выражение («икс плюс один в квадрате»)
    private static boolean stealsBase(Ast item) {
        return item instanceof Ast.Script s && s.sup() != null && s.sub() == null
                && !isBigOp(s.base()) && SynGen.isLeaf(single(s.base()));
    }

    // аргумент конструкции — содержимое слота
    private String arg(Ast node) {
        return node instanceof Ast.Row r ? row(r.items()) : node(node);
    }

    // аргумент после ключевого слова (показатель, граница, степень корня): один элемент или (…)
    private String unit(Ast node) {
        if (node instanceof Ast.Row r) return r.items().size() == 1 ? unit(r.items().get(0)) : paren(r);
        return SynGen.isLeaf(node) ? node(node) : paren(node);
    }

    // несколько элементов после ключевого слова — в скобках, один элемент — как есть
    private String one(List<Ast> items) {
        return items.size() == 1 ? unit(items.get(0)) : paren(new Ast.Row(new ArrayList<>(items)));
    }

    private String paren(Ast node) {
        return "(" + (node instanceof Ast.Row r ? row(r.items()) : node(node)) + ")";
    }

    // основание степени: буква или число — как есть, скобки — свои, остальное — в скобках
    private String base(Ast b) {
        if (b instanceof Ast.Group) return node(b);
        if (b instanceof Ast.Row r) return r.items().size() == 1 ? base(r.items().get(0)) : paren(r);
        return SynGen.isLeaf(b) ? node(b) : paren(b);
    }

    // аргумент акцента — то, над чем черта: несколько элементов в скобках, конструкция тоже
    private String accentBody(Ast a) {
        if (a instanceof Ast.Row r) return r.items().size() == 1 ? accentBody(r.items().get(0)) : paren(r);
        return SynGen.isLeaf(a) || a instanceof Ast.Group ? node(a) : paren(a);
    }

    // --- отдельные узлы ---

    private String node(Ast node) {
        return switch (node) {
            case Ast.Row r -> row(r.items());
            case Ast.Num n -> n.text().isEmpty() ? "" : number(n.text());
            case Ast.Ident id -> ident(id);
            case Ast.Func f -> FUNCS.getOrDefault(f.name(), f.name());
            case Ast.Oper op -> ",".equals(op.unicode()) ? "запятая" : OPS.getOrDefault(op.unicode(), op.unicode());
            case Ast.Frac f -> "дробь числитель " + arg(f.num()) + " знаменатель " + arg(f.den());
            case Ast.Sqrt s -> "корень из " + arg(s.arg());
            case Ast.Root r -> "корень степени " + unit(r.index()) + " из " + arg(r.arg());
            case Ast.Group g -> switch (g.open()) {
                case '|' -> "модуль " + unit(g.inner());
                case '\u2016' -> "норма " + unit(g.inner());
                case '\u230A' -> "пол " + unit(g.inner());
                case '\u2308' -> "потолок " + unit(g.inner());
                default -> "" + g.open() + arg(g.inner()) + g.close();
            };
            case Ast.Matrix m -> matrix(m);
            case Ast.Script s when isBigOp(s.base()) -> bigOp(s, List.of());
            case Ast.Script s -> script(s);
            case Ast.BigOp b -> bigOp(b, List.of());
            case Ast.Accent a -> accentBody(a.arg()) + ACCENTS.getOrDefault(a.kind(), "");
        };
    }

    // «икс с индексом один», «икс в квадрате», «икс в степени эн»
    private String script(Ast.Script s) {
        StringBuilder sb = new StringBuilder(base(s.base()));
        if (s.sub() != null) sb.append(" с индексом ").append(unit(s.sub()));
        if (s.sup() != null) {
            int primes = Ast.primes(s.sup()); // производная штрихом: f′, f″
            boolean square = single(s.sup()) instanceof Ast.Num n && "2".equals(n.text());
            boolean cube = single(s.sup()) instanceof Ast.Num n && "3".equals(n.text());
            sb.append(primes == 1 ? " штрих" : primes == 2 ? " двойной штрих" : primes == 3 ? " тройной штрих"
                    : square ? " в квадрате" : cube ? " в кубе" : " в степени " + unit(s.sup()));
        }
        return sb.toString();
    }

    // матрица: «матрица (а, бэ; це, дэ)», «матрица [а, бэ; це, дэ]»,
    // «определитель (а, бэ; це, дэ)» — у определителя черты не пишутся, слово их
    // уже означает; «матрица без скобок а, бэ; це, дэ». запятая разделяет клетки,
    // точка с запятой — строки. система уравнений и совокупность — одна скобка
    // слева, её заменяет слово: «система (а = бэ; це = дэ)», «совокупность (…)»
    private String matrix(Ast.Matrix m) {
        boolean system = m.close() == 0 && m.open() != 0;
        StringBuilder sb = new StringBuilder(system ? (m.open() == '{' ? "система" : "совокупность")
                : m.open() == '|' ? "определитель" : "матрица");
        // показывать ли скобки: у определителя и без скобок их нет
        boolean bars = !system && m.open() != 0 && m.open() != '|';
        if (m.open() == 0) sb.append(" без скобок ");
        else if (bars) sb.append(' ').append(m.open());
        else if (system) sb.append(" (");
        else sb.append(' ');
        for (int r = 0; r < m.rows().size(); r++) {
            if (r > 0) sb.append("; ");
            List<Ast> row = m.rows().get(r);
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) sb.append(", ");
                Ast cell = row.get(c);
                if (cell instanceof Ast.Row r2 && r2.items().size() > 1) sb.append(row(r2.items()));
                else if (!Ast.isBlank(cell)) sb.append(node(cell));
            }
        }
        if (bars) sb.append(m.close());
        else if (system) sb.append(')');
        return sb.toString();
    }

    // большой оператор: «интеграл от A до B выражение», «сумма по эн от A до B выражение», «предел … при …»
    private String bigOp(Ast item, List<Ast> rest) {
        Ast.Limits limits = Ast.limitsOf(item);
        Ast.BigOp big = limits.sign();
        Ast lower = limits.lower();
        Ast upper = limits.upper();
        if (big.under()) return lim(big.unicode(), lower, rest);
        boolean sum = SUM_LIKE.contains(big.unicode());
        StringBuilder sb = new StringBuilder(switch (big.unicode()) {
            case "\u222B" -> "интеграл";
            case "\u222C" -> "двойной интеграл";
            case "\u222D" -> "тройной интеграл";
            case "\u222E" -> "криволинейный интеграл";
            case "\u222F" -> "поверхностный интеграл";
            case "\u2230" -> "объемный интеграл";
            case "\u2211" -> "сумма";
            case "\u2210" -> "копроизведение";
            case "\u222A" -> "объединение";
            case "\u2229" -> "пересечение";
            default -> "произведение";
        });
        List<Ast> low = Ast.items(lower);
        if (sum && low.size() >= 3 && low.get(0) instanceof Ast.Ident && isEq(low.get(1))) {
            sb.append(" по ").append(unit(low.get(0))); // нижний предел суммы «по эн от один»: n = 1
            low = low.subList(2, low.size());
        }
        if (low.isEmpty()) {
            if (upper != null) sb.append(" от ()"); // только верхний предел
        } else {
            sb.append(" от ").append(low.size() == 1 ? cased(low.get(0), GENITIVE) : one(low));
        }
        if (upper != null) sb.append(" до ").append(cased(upper, GENITIVE));
        if (!rest.isEmpty()) sb.append(" от ").append(row(rest));
        return sb.toString();
    }

    // условие снизу: «предел A при икс стремится к нулю», «максимум A при икс больше нуля»; A — остаток строки
    private String lim(String name, Ast cond, List<Ast> rest) {
        StringBuilder sb = new StringBuilder(LIMS.getOrDefault(name, name));
        if (cond != null && rest.stream().anyMatch(RuGen::isBigOp)) {
            // условие пишем сразу за словом: «предел при (n = 1) это инфимум бэ» —
            // иначе «при …» досталось бы вложенному оператору (limEnd считает его вложенным)
            sb.append(" при ").append(arg(cond)).append(" это ").append(row(rest));
            return sb.toString();
        }
        if (!rest.isEmpty()) sb.append(' ').append(row(rest));
        if (cond != null) {
            sb.append(" при ");
            List<Ast> c = Ast.items(cond);
            int arrow = -1;
            for (int i = 0; i < c.size(); i++) {
                if (c.get(i) instanceof Ast.Oper op && "\u2192".equals(op.unicode())) arrow = i;
            }
            if (arrow < 0) {
                sb.append(arg(cond)); // произвольное условие: «при икс больше нуля»
            } else {
                List<Ast> value = c.subList(arrow + 1, c.size());
                List<Ast> variable = c.subList(0, arrow);
                if (!variable.isEmpty()) sb.append(row(variable));
                sb.append(" стремится к ").append(value.size() == 1 ? cased(value.get(0), DATIVE) : one(value));
            }
        }
        return sb.toString();
    }

    // граница или значение условия в нужном падеже: «от нуля до единицы», «стремится к нулю»
    private String cased(Ast node, String[] numbers) {
        Ast single = single(node);
        if (single instanceof Ast.Num n && n.text().matches("\\d{1,2}")) {
            int value = Integer.parseInt(n.text());
            if (value < numbers.length) return numbers[value];
        }
        if (single instanceof Ast.Oper op && "\u221E".equals(op.unicode())) return "бесконечности";
        // имя функции пределом не бывает: «от (логарифм)», иначе оно стало бы началом выражения
        if (single instanceof Ast.Func) return paren(node);
        return unit(node);
    }

    // --- листья ---

    private static String number(String text) {
        if (!text.matches("\\d{1,3}")) return text;
        int value = Integer.parseInt(text);
        if (value <= 20) return NUMBERS[value];
        if (value == 100) return NUMBERS[NUMBERS.length - 1]; // «сто»
        if (value % 10 == 0 && value < 100) return NUMBERS[18 + value / 10]; // 30 → «тридцать»
        return text;
    }

    private static String ident(Ast.Ident id) {
        String key = id.unicode().length() == 1 ? id.unicode() : id.name();
        String ru = LETTERS.get(key);
        if (ru != null) return ru;
        return Lexer.GREEK.containsKey(id.name()) ? id.name() : id.unicode(); // «Gamma» — именем
    }

    // --- служебное ---

    // большой оператор — сам по себе или со своими пределами
    static boolean isBigOp(Ast node) {
        return node instanceof Ast.BigOp || node instanceof Ast.Script s && s.base() instanceof Ast.BigOp;
    }

    // конструкция, берущая остаток фразы в свой аргумент
    private static boolean consumesRest(Ast node) {
        if (node instanceof Ast.Frac || node instanceof Ast.Sqrt || node instanceof Ast.Root || isBigOp(node)) return true;
        if (node instanceof Ast.Matrix m) return m.open() == 0; // клетки без скобок идут до конца фразы
        // модуль, норма, пол и потолок в тексте пишутся словом, за которым идёт остаток фразы
        return node instanceof Ast.Group g && "|\u2016\u230A\u2308".indexOf(g.open()) >= 0;
    }

    private static boolean isEq(Ast node) {
        return node instanceof Ast.Oper op && "=".equals(op.unicode());
    }

    private static boolean isParens(Ast node) {
        return node instanceof Ast.Group g && g.open() == '(';
    }

    // строка из одного элемента — этот элемент
    private static Ast single(Ast node) {
        return node instanceof Ast.Row r && r.items().size() == 1 ? r.items().get(0) : node;
    }

    private static void add(List<String> parts, String text) {
        if (!text.isBlank()) parts.add(text);
    }

    private RuGen() {}
}
