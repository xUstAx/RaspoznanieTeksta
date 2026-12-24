package formulagen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

import static formulagen.RuWords.Tag.*;

// сборка дерева формулы из размеченных слов. это и есть русский разбор
//
// идём по фразе как по речи. конструкция (дробь, корень, интеграл, сумма, предел)
// забирает остаток фразы себе в аргумент, а запятая или слово «это» этот аргумент
// закрывает и формула продолжается дальше:
//   «корень из икс в квадрате, это разделить на икс минус два»
//   -> (корень из икс в квадрате) / (икс − два)
// скобки тоже ограничивают аргумент: «(икс плюс один) в квадрате»
final class Assembler {

    // знаки с ролью O: символ в тексте («≤») либо слово «больше»/«меньше» из словаря
    private static final Set<String> SIGN_PAYLOADS = Set.of(
            "+", "\u2212", "\u22C5", "\u00D7", "=", "<", ">", "\u2264", "\u2265", "\u2260", "\u2248",
            "\u2192", "\u00B1", "\u2213", "\u221E", "\u2202", "\u2207", "\u2200", "\u2203",
            "\u2208", "\u2209", "\u2282", "\u222A", "\u2229", "\u2205", "\u2261");

    // заканчивает аргумент конструкции
    private static final Set<String> BOUNDARIES = Set.of(",", ";", "это");

    // знаки операций и отношений — сами по себе основанием степени не бывают
    private static final Set<String> BINARY_SIGNS = Set.of(
            "+", "\u2212", "\u22C5", "\u00D7", "=", "<", ">", "\u2264", "\u2265", "\u2260", "\u2248",
            "\u2192", "\u00B1", "\u2213", ",");

    // слово-акцент → вид акцента в дереве
    private static final Map<String, String> ACCENTS = Map.ofEntries(
            Map.entry("черта", "bar"), Map.entry("вектор", "vec"), Map.entry("шляпка", "hat"),
            Map.entry("тильда", "tilde"), Map.entry("точка", "dot"), Map.entry("точки", "ddot"),
            Map.entry("ударение", "acute"), Map.entry("гравис", "grave"), Map.entry("галочка", "check"),
            Map.entry("бревис", "breve"));

    private final List<RuWords.Tagged> words;

    private Assembler(List<RuWords.Tagged> words) {
        this.words = words;
    }

    // размеченные слова → дерево формулы
    static Ast.Row assemble(List<RuWords.Tagged> tagged) {
        List<RuWords.Tagged> ws = stripFillers(tagged);
        if (ws.isEmpty()) {
            throw new FormulaException("Описание пустое: нет узнаваемых слов");
        }
        Ast node = new Assembler(ws).range(0, ws.size());
        return node instanceof Ast.Row r ? r : new Ast.Row(List.of(node));
    }

    // убирает слова-заполнители (O без смысла), маркеры («числитель», «из», «в», «по») остаются
    private static List<RuWords.Tagged> stripFillers(List<RuWords.Tagged> in) {
        List<RuWords.Tagged> out = new ArrayList<>();
        for (RuWords.Tagged t : in) {
            if (t.tag() != O || !t.payload().isEmpty()) out.add(t);
        }
        return out;
    }

    // --- последовательности ---

    // элементы одной строки формулы, набираются по ходу фразы (в том числе через запятую)
    private static final class Items {
        final List<Ast> nodes = new ArrayList<>();
        // где стоят границы фразы (запятая, «это»): аргумент конструкции за них не заходит
        private final List<Integer> boundaries = new ArrayList<>();

        void bounded() {
            boundaries.add(nodes.size());
        }

        // где начинается последнее выражение: после последней границы
        int floor() {
            return boundaries.isEmpty() ? 0 : boundaries.get(boundaries.size() - 1);
        }
    }

    // часть фразы — аргумент конструкции: узел и позиция где фраза остановилась
    private record Part(Ast node, int end) {}

    // аргумент после ключевого слова: узел и позиция после него
    private record Unit(Ast node, int next) {}

    // последовательность [from, to): несколько элементов — строка, один — сам узел
    private Ast range(int from, int to) {
        Items all = new Items();
        int pos = from;
        while (pos < to) {
            pos = seq(all, pos, to);
            boolean boundary = false;
            while (pos < to && isBoundary(words.get(pos))) { // запятая, «это» — разделитель внутри строки
                pos++;
                boundary = true;
            }
            if (boundary) all.bounded();
        }
        return rowOf(all.nodes);
    }

    // аргумент конструкции: остаток фразы до конца диапазона или до границы (сама граница остаётся)
    private Part part(int from, int to) {
        Items part = new Items();
        int end = seq(part, from, to);
        return new Part(rowOf(part.nodes), end);
    }

    private int seq(Items items, int from, int to) {
        int i = from;
        while (i < to && !isBoundary(words.get(i))) {
            i = item(items, i, to);
        }
        return i;
    }

    // один элемент последовательности в позиции i; возращает позицию следующего
    private int item(Items items, int i, int to) {
        RuWords.Tagged t = words.get(i);
        if (isOpen(t)) {
            int close = closeOf(i, to);
            items.nodes.add(group(t.payload(), range(i + 1, close), words.get(close).payload()));
            return close + 1;
        }
        if (isClose(t)) {
            throw new FormulaException("Лишняя закрывающая скобка «" + t.payload() + "»");
        }
        switch (t.tag()) {
            case NUM, VAR -> {
                if (!t.payload().isEmpty()) items.nodes.add(nodeOf(t));
                return i + 1;
            }
            case FUNC -> {
                return func(i, to, items);
            }
            case ADD, SUB, MUL, EQ -> {
                items.nodes.add(new Ast.Oper(t.payload()));
                return i + 1;
            }
            case DIV -> {
                return division(i, to, items);
            }
            case POW -> {
                return power(i, to, items);
            }
            case LIM -> {
                return lim(i, to, items);
            }
            case FRAC -> {
                return frac(i, to, items);
            }
            case INT, SUM, PROD -> {
                return bigOp(i, to, items);
            }
            case SQRT, ROOT -> {
                return root(i, to, items);
            }
            case O -> {
                if (is(t, "индекс")) return index(i, to, items);
                if (is(t, "модуль")) return fenced(i, to, items, '|');
                if (is(t, "норма")) return fenced(i, to, items, '\u2016');   // ‖x‖
                if (is(t, "пол")) return fenced(i, to, items, '\u230A');     // ⌊x⌋
                if (is(t, "потолок")) return fenced(i, to, items, '\u2308'); // ⌈x⌉
                if (is(t, "матрица")) return matrix(i, to, items, '(', ')');
                if (is(t, "определитель")) return matrix(i, to, items, '|', '|');
                // «система (…; …)» и «совокупность (…; …)»: одна скобка слева, строки через точку с запятой
                if (is(t, "система")) return matrix(i, to, items, '{', (char) 0);
                if (is(t, "совокупность")) return matrix(i, to, items, '[', (char) 0);
                if (is(t, "факториал")) { // «эн факториал» → n!
                    items.nodes.add(new Ast.Oper("!"));
                    return i + 1;
                }
                if (is(t, "штрих")) return prime(i, items);
                if (is(t, "производная")) return prefixPrime(i, to, items);
                String accent = ACCENTS.get(t.payload());
                if (accent != null) {
                    // «с тремя точками» — три точки, «с точками» и «с двумя точками» — две
                    if ("точки".equals(t.payload()) && is(wordBefore(i), "тремя")) accent = "dddot";
                    return accent(i, accent, items);
                }
                if (is(t, "запятая")) {
                    items.nodes.add(new Ast.Oper(","));
                    return i + 1;
                }
                if (SIGN_PAYLOADS.contains(t.payload())) items.nodes.add(new Ast.Oper(t.payload()));
                return i + 1; // служебные слова: «от», «до», «к», «по», «на», «из», «в», «числитель» …
            }
            default -> {
                return i + 1;
            }
        }
    }

    // --- конструкции ---

    // дробь: «дробь числитель A знаменатель B» или «отношение A к B»; вложенные дроби в A пропускаются
    private int frac(int marker, int to, Items items) {
        int split = fracEnd(marker + 1, to);
        if (split < 0) {
            throw new FormulaException("В дроби не найдена граница: напишите «… числитель … знаменатель …» или «… к …»");
        }
        int numFrom = marker + 1;
        if (numFrom < split && is(words.get(numFrom), "числитель")) numFrom++;
        Part den = part(split + 1, to);
        items.nodes.add(new Ast.Frac(range(numFrom, split), den.node()));
        return den.end();
    }

    // «A делить [на] B»: A — уже набранные элементы строки, B — остаток фразы
    private int division(int marker, int to, Items items) {
        if (items.nodes.isEmpty()) {
            throw new FormulaException("Перед «делить» нет выражения");
        }
        Ast num = rowOf(new ArrayList<>(items.nodes));
        Part den = part(afterDivider(marker + 1, to), to);
        items.nodes.clear();
        items.boundaries.clear();
        items.nodes.add(new Ast.Frac(num, den.node()));
        return den.end();
    }

    // корень: «корень из A», «корень степени N из A», «корень третьей степени из A»
    private int root(int marker, int to, Items items) {
        int iz = rootEnd(marker + 1, to);
        int before = iz >= 0 ? iz : to;
        Ast index = null;
        for (int i = marker + 1; i < before; i++) {
            if (!isDegreeWord(words.get(i))) continue;
            if (i + 1 < before && (isAtom(words.get(i + 1)) || isOpen(words.get(i + 1)))) {
                index = unit(i + 1, to, "После «степени» ожидается число, переменная или (…)").node();
            } else if (i > marker + 1 && isAtom(words.get(i - 1))) {
                index = nodeOf(words.get(i - 1)); // «третьей степени», «эн степени»
            }
            break;
        }
        Part arg = part(iz >= 0 ? iz + 1 : marker + 1, to);
        items.nodes.add(index == null ? new Ast.Sqrt(arg.node()) : new Ast.Root(index, arg.node()));
        return arg.end();
    }

    // интеграл, сумма, произведение: «[по V] от A до B выражение» — выражение забирает остаток фразы
    private int bigOp(int marker, int to, Items items) {
        RuWords.Tagged m = words.get(marker);
        boolean integral = m.tag() == INT;
        String sign = bigOpSign(marker);
        int i = marker + 1;
        Ast var = null;
        if (!integral && i + 1 < to && is(words.get(i), "по")
                && words.get(i + 1).tag() == VAR && !words.get(i + 1).payload().isEmpty()) {
            var = nodeOf(words.get(i + 1));
            i += 2;
        }
        Ast sub = null;
        Ast sup = null;
        if (i < to && words.get(i).tag() == FROM && i + 1 < to && isLimitStart(words.get(i + 1))) {
            Unit low = unit(i + 1, to, "После «от» ожидается число, переменная или (…)");
            int after = low.next();
            if (after < to && words.get(after).tag() == TO && after + 1 < to && isLimitStart(words.get(after + 1))) {
                Unit up = unit(after + 1, to, "После «до» ожидается число, переменная или (…)");
                sub = low.node();
                sup = up.node();
                i = up.next();
            } else if (after < to && words.get(after).tag() == FROM) {
                sub = low.node(); // «интеграл от C от F ds» — только нижний предел
                i = after;
            }
        }
        if (sub == null && sup == null && i < to && words.get(i).tag() == FROM) i++; // одиночное «от» — начало выражения
        Part body = part(i, to);
        // нижний предел суммы: «по эн от один» → n = 1
        if (var != null && sub != null) sub = new Ast.Row(new ArrayList<>(List.of(var, new Ast.Oper("="), sub)));
        // пустой нижний предел при непустом верхнем — «от () до единицы» — значит что его нет
        if (sub instanceof Ast.Row r && r.items().isEmpty() && !(sup instanceof Ast.Row u && u.items().isEmpty())) {
            sub = null;
        }
        Ast head = sub == null && sup == null
                ? new Ast.BigOp(sign, null, null, false)
                : new Ast.Script(new Ast.BigOp(sign, null, null, false), sub, sup);
        items.nodes.add(concat(head, body.node()));
        return body.end();
    }

    // знак большого оператора: вид интеграла задаёт слово перед ним («двойной»,
    // «тройной», «криволинейный», «поверхностный», «объемный»); у суммы и
    // произведения знак может лежать в самом слове («копроизведение», «объединение»)
    private String bigOpSign(int marker) {
        RuWords.Tagged m = words.get(marker);
        if (m.tag() == INT) {
            RuWords.Tagged before = wordBefore(marker);
            if (is(before, "двойной")) return "\u222C";
            if (is(before, "тройной")) return "\u222D";
            if (is(before, "криволинейный")) return "\u222E";
            if (is(before, "поверхностный")) return "\u222F";
            if (is(before, "объемный")) return "\u2230";
            return "\u222B";
        }
        if (!m.payload().isEmpty()) return m.payload();
        return m.tag() == SUM ? "\u2211" : "\u220F";
    }

    // операция с условием снизу: «предел A при икс стремится к нулю»,
    // «максимум A при икс больше нуля». условие — либо «V стремится к X»,
    // либо любая запись до конца фразы. без «при» — просто знак lim
    private int lim(int marker, int to, Items items) {
        RuWords.Tagged m = words.get(marker);
        String name = m.payload().isEmpty() ? "lim" : m.payload();
        int condAt = limEnd(marker + 1, to);
        if (condAt < 0) {
            items.nodes.add(new Ast.BigOp(name, null, null, true));
            return marker + 1;
        }
        Ast arg = range(marker + 1, condAt);
        int i = condAt + 1;
        Ast cond;
        int next;
        if (tendsTo(i, to)) {
            Ast v = nodeOf(words.get(i));
            i++;
            while (i < to && words.get(i).tag() == TO && !"к".equals(words.get(i).payload())) i++; // «стремится»
            i++; // «к»
            Unit u = unit(i, to, "После «стремится к» ожидается число, переменная или (…)");
            cond = new Ast.Row(new ArrayList<>(List.of(v, new Ast.Oper("\u2192"), u.node())));
            next = u.next();
        } else {
            int stop = boundaryAt(i, to); // условие — до границы фразы, хвост продолжит строку
            cond = range(i, stop);
            next = stop;
        }
        items.nodes.add(concat(new Ast.BigOp(name, cond, null, true), arg));
        return next;
    }

    // начинается ли фраза с «переменная стремится к …»
    private boolean tendsTo(int i, int to) {
        if (i >= to || words.get(i).tag() != VAR || words.get(i).payload().isEmpty()) return false;
        int j = i + 1;
        while (j < to && words.get(j).tag() == TO && !"к".equals(words.get(j).payload())) j++;
        return j < to && words.get(j).tag() == TO && "к".equals(words.get(j).payload());
    }

    // выражение в паре одинаковых ограничителей: «модуль (A)», «модуль A», «норма (A)», «пол (A)», «потолок (A)»
    private int fenced(int marker, int to, Items items, char open) {
        int next = marker + 1;
        Ast inner;
        if (next < to && isOpen(words.get(next)) && "(".equals(words.get(next).payload())) {
            int close = closeOf(next, to);
            inner = range(next + 1, close);
            next = close + 1;
        } else {
            Part rest = part(next, to);
            inner = rest.node();
            next = rest.end();
        }
        items.nodes.add(new Ast.Group(open, inner, fenceClose(open)));
        return next;
    }

    // парный ограничитель: ⌊ → ⌋, ⌈ → ⌉; черта и двойная черта закрывают сами себя
    private static char fenceClose(char open) {
        return switch (open) {
            case '\u230A' -> '\u230B';
            case '\u2308' -> '\u2309';
            default -> open;
        };
    }

    // есть ли между from и to запятая или точка с запятой на верхнем уровне скобок
    private boolean separators(int from, int to) {
        return scan(from, to, (i, depth) -> depth == 0 && (is(words.get(i), ",") || is(words.get(i), ";"))) >= 0;
    }

    // первая граница фразы (запятая, «это») на верхнем уровне скобок в [from, to) — или to
    private int boundaryAt(int from, int to) {
        int at = scan(from, to, (i, depth) -> depth == 0 && isBoundary(words.get(i)));
        return at < 0 ? to : at;
    }

    // матрица: «матрица (а, бэ; це, дэ)», «определитель (…)», «матрица […]»,
    // «матрица без скобок …» — запятая разделяет клетки строки, точка с
    // запятой — строки. без скобок клетки идут до конца фразы. так же устроены
    // система (defaultClose == 0, скобка только слева) и совокупность
    private int matrix(int marker, int to, Items items, char defaultOpen, char defaultClose) {
        int i = marker + 1;
        char open = defaultOpen;
        char close = defaultClose;
        boolean plain = i + 1 < to && is(words.get(i), "без") && is(words.get(i + 1), "скобок"); // «без скобок»
        if (plain) {
            open = 0;
            close = 0;
            i += 2;
        }
        int end = to;
        boolean braced = false;
        if (!plain && i < to && isOpen(words.get(i))) {
            char next = words.get(i).payload().charAt(0);
            int closeAt = closeOf(i, to);
            // скобки после «матрица» — всегда контейнер клеток; после «определитель» круглые скобки —
            // контейнер, только если в них лежат клетки через запятую, иначе это скобки первой клетки
            boolean container = defaultOpen != '|' || next != '(' || separators(i + 1, closeAt);
            if (container) {
                // у системы и совокупности скобку задаёт слово, скобка в тексте — только контейнер клеток
                if (defaultClose != 0 && (defaultOpen != '|' || next != '(')) {
                    open = next;
                    close = next == '(' ? ')' : next == '[' ? ']' : '}';
                }
                end = closeAt;
                i++;
                braced = true;
            }
        }
        if (!braced && defaultClose == 0 && defaultOpen != 0) {
            // система без скобок идёт до конца фразы или до слова «это» — дальше формула продолжается
            int stop = scan(i, to, (k, depth) -> depth == 0 && is(words.get(k), "это"));
            end = stop < 0 ? to : stop;
        }
        List<List<Ast>> rows = new ArrayList<>();
        List<Ast> row = new ArrayList<>();
        int from = i;
        int depth = 0;
        for (int k = i; k < end; k++) {
            RuWords.Tagged t = words.get(k);
            if (isOpen(t)) {
                depth++;
            } else if (isClose(t)) {
                depth--;
            } else if (depth == 0 && (is(t, ",") || is(t, ";"))) {
                // запятая перед «это» в системе без скобок («игрек равно два, это плюс один») —
                // пустой строки после неё нет. в скобках запятая в конце задаёт пустую клетку
                if (k == end - 1 && !braced && defaultClose == 0 && ",".equals(t.payload())) continue;
                row.add(range(from, k));
                if (is(t, ";")) {
                    rows.add(row);
                    row = new ArrayList<>();
                }
                from = k + 1;
            }
        }
        row.add(range(from, end));
        rows.add(row);
        items.nodes.add(Ast.matrix(rows, open, close));
        return braced ? end + 1 : end;
    }

    // функция: «синус от икс», «синус от (икс плюс один)», «синус (икс)» — имя и аргумент в скобках
    private int func(int marker, int to, Items items) {
        items.nodes.add(new Ast.Func(words.get(marker).payload()));
        int j = marker + 1;
        boolean of = false;
        if (j < to && words.get(j).tag() == FROM) { // «синус от …»
            j++;
            of = true;
        }
        if (j < to && isOpen(words.get(j)) && "(".equals(words.get(j).payload())) {
            int close = closeOf(j, to);
            items.nodes.add(new Ast.Group('(', range(j + 1, close), ')'));
            return close + 1;
        }
        if (of && j < to && isAtom(words.get(j))) {
            items.nodes.add(new Ast.Group('(', nodeOf(words.get(j)), ')'));
            return j + 1;
        }
        return marker + 1;
    }

    // степень: «… в квадрате», «… в кубе», «… в третьей степени», «… в степени N» или «… в степени (…)»
    private int power(int marker, int to, Items items) {
        RuWords.Tagged t = words.get(marker);
        Ast sup;
        int next = marker + 1;
        if (!t.payload().isEmpty()) {
            sup = new Ast.Num(t.payload());
            if (next < to && isDegreeWord(words.get(next))) next++; // «в третьей степени»
        } else {
            Unit u = unit(next, to, "После «в степени» ожидается число, переменная или (…)");
            sup = u.node();
            next = u.next();
        }
        items.nodes.add(script(base(takeBase(items, "Перед степенью нет выражения: напишите «икс в квадрате»")), null, sup));
        return next;
    }

    // нижний индекс: «икс с индексом один»
    private int index(int marker, int to, Items items) {
        Unit u = unit(marker + 1, to, "После «индекс» ожидается число, переменная или (…)");
        items.nodes.add(script(last(items, "Перед «индексом» нет выражения"), u.node(), null));
        return u.next();
    }

    // производная словом впереди: «производная эф», «производная от (икс плюс игрек)» — штрих ставится следующему выражению
    private int prefixPrime(int marker, int to, Items items) {
        int i = marker + 1;
        if (i < to && words.get(i).tag() == FROM && !"при".equals(words.get(i).payload())) i++; // «производная от …»
        Items one = new Items();
        int end = item(one, i, to);
        items.nodes.add(script(rowOf(one.nodes), null, Ast.primeMarks(1)));
        return end;
    }

    // производная штрихом: «эф штрих», «эф двойной штрих», «икс тройной штрих» — относится к последнему элементу
    private int prime(int marker, Items items) {
        RuWords.Tagged before = wordBefore(marker);
        int count = is(before, "двойной") ? 2 : is(before, "тройной") ? 3 : 1;
        Ast arg = last(items, "Перед «штрихом» нет выражения");
        items.nodes.add(script(arg, null, Ast.primeMarks(count)));
        return marker + 1;
    }

    // акцент: «икс с чертой», «(икс плюс один) с вектором» — относится к последнему элементу
    private int accent(int marker, String kind, Items items) {
        Ast arg = last(items, "Перед «с чертой» нет выражения");
        // скобки перед акцентом только группируют: черта идёт над их содержимым
        if (arg instanceof Ast.Group g && g.open() == '(' && g.inner() instanceof Ast.Row r) arg = r;
        items.nodes.add(new Ast.Accent(kind, arg));
        return marker + 1;
    }

    // --- степени и скобки ---

    // основание степени из взятых элементов: одно — как есть, несколько — в скобках («икс плюс один в квадрате»)
    private static Ast base(List<Ast> taken) {
        if (taken.size() == 1) return taken.get(0);
        return new Ast.Group('(', new Ast.Row(taken), ')');
    }

    // последнее выражение перед маркером степени — его основание. выражение со
    // знаками берётся целиком («икс плюс один в квадрате» → икс плюс один), а
    // произведение «два икс» — только последний сомножитель (→ два·икс²).
    // Граница фразы («икс плюс, игрек в квадрате») останавливает основание.
    // Возвращает взятые элементы и убирает их из последовательности
    private static List<Ast> takeBase(Items items, String error) {
        List<Ast> list = items.nodes;
        if (list.isEmpty() || items.floor() >= list.size()) throw new FormulaException(error);
        int end = list.size();
        int start = end;
        while (start > 0 && isPlain(list.get(start - 1))) start--;
        start = Math.max(start, items.floor());
        if (start == end) start = end - 1; // перед маркером готовая конструкция: «(икс плюс один) в квадрате»
        // знаки по краям в основание не входят: унарный минус остаётся снаружи, знак перед степенью — ошибка
        while (start < end - 1 && list.get(start) instanceof Ast.Oper) start++;
        while (end > start + 1 && list.get(end - 1) instanceof Ast.Oper) end--;
        if (end - start == 1 && isBinary(list.get(start))) throw new FormulaException(error);
        boolean product = list.subList(start, end).stream().noneMatch(a -> a instanceof Ast.Oper);
        if (product && end - start > 1) start = end - 1; // «два икс» — только икс
        List<Ast> taken = new ArrayList<>(list.subList(start, end));
        list.subList(start, end).clear();
        return taken;
    }

    // знак, который не бывает сам по себе: «плюс в квадрате» — ошибка (а «бесконечность в квадрате» — нет)
    private static boolean isBinary(Ast node) {
        return node instanceof Ast.Oper op && BINARY_SIGNS.contains(op.unicode());
    }

    // индексы сливаются: «икс с индексом один в степени два» — один узел, а не два вложенных
    private static Ast script(Ast base, Ast sub, Ast sup) {
        if (base instanceof Ast.Script s) {
            if (s.sub() == null && s.sup() != null && sub != null && sup == null) {
                return new Ast.Script(s.base(), sub, s.sup());
            }
            if (s.sup() == null && s.sub() != null && sup != null && sub == null) {
                return new Ast.Script(s.base(), s.sub(), sup);
            }
        }
        return new Ast.Script(base, sub, sup);
    }

    // скобочная группа. круглые скобки вокруг одной конструкции — только ограничители: «(корень из икс)» → корень из икс.
    // Скобки в скобках остаются двумя: «((икс плюс один))» → ((x + 1))
    private static Ast group(String open, Ast inner, String close) {
        boolean nested = inner instanceof Ast.Group g && g.open() == '(';
        boolean service = "(".equals(open) && !nested && !(inner instanceof Ast.Row) && !SynGen.isLeaf(inner);
        return service ? inner : new Ast.Group(open.charAt(0), inner, close.charAt(0));
    }

    // --- вспомогательные ---

    // идёт по словам [from, to) и считает скобки. для каждого слова вызывает
    // check с его позицией и глубиной; где check первый раз сказал «да» — та
    // позиция и возвращается. не нашлось — -1
    private int scan(int from, int to, BiPredicate<Integer, Integer> check) {
        for (int i = from, depth = 0; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            if (isOpen(t)) depth++;
            else if (isClose(t)) depth--;
            if (check.test(i, depth)) return i;
        }
        return -1;
    }

    // позиция «из» после «корень» в текущей фразе (до запятой), на верхнем уровне скобок
    private int rootEnd(int from, int to) {
        int at = scan(from, to, (i, depth) -> depth == 0 && (is(words.get(i), "из") || isBoundary(words.get(i))));
        return at >= 0 && is(words.get(at), "из") ? at : -1;
    }

    // позиция «знаменатель» или «к», закрывающих дробь, в текущей фразе; вложенные дроби пропускаются
    private int fracEnd(int from, int to) {
        int depth = 0;
        int nested = 0;
        for (int i = from; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            if (isOpen(t)) depth++;
            else if (isClose(t)) depth--;
            else if (depth > 0 || isBoundary(t)) continue;
            else if (t.tag() == FRAC) nested++;
            else if (isFracSplitter(i)) {
                if (nested == 0) return i;
                nested--;
            }
        }
        return -1;
    }

    // «знаменатель» либо «к», но не из условия предела («стремится к»)
    private boolean isFracSplitter(int i) {
        RuWords.Tagged t = words.get(i);
        if (is(t, "знаменатель")) return true;
        return t.tag() == TO && "к".equals(t.payload()) && (i == 0 || words.get(i - 1).tag() != TO);
    }

    // позиция «при», закрывающего предел, в текущей фразе; вложенные пределы пропускаются
    private int limEnd(int from, int to) {
        int depth = 0;
        int nested = 0;
        for (int i = from; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            if (isOpen(t)) depth++;
            else if (isClose(t)) depth--;
            else if (depth > 0 || isBoundary(t)) continue;
            else if (t.tag() == LIM) nested++;
            else if (t.tag() == FROM && "при".equals(t.payload())) {
                if (nested == 0) return i;
                nested--;
            }
        }
        return -1;
    }

    // позиция закрывающей скобки для открывающей в позиции open
    private int closeOf(int open, int to) {
        int at = scan(open, to, (i, depth) -> depth == 0 && isClose(words.get(i)));
        if (at < 0) throw new FormulaException("Не закрыта скобка «" + words.get(open).payload() + "»");
        return at;
    }

    // аргумент после ключевого слова: число, переменная или (…) — скобки сдесь только ограничивают
    private Unit unit(int from, int to, String error) {
        if (from < to) {
            RuWords.Tagged t = words.get(from);
            if (isOpen(t) && "(".equals(t.payload())) {
                int close = closeOf(from, to);
                return new Unit(range(from + 1, close), close + 1);
            }
            if (isAtom(t)) return new Unit(nodeOf(t), from + 1);
        }
        throw new FormulaException(error);
    }

    // пропускает «на» после «делить»/«разделить»
    private int afterDivider(int i, int to) {
        return i < to && is(words.get(i), "на") ? i + 1 : i;
    }

    // последний элемент последовательности (забирается как основание или аргумент)
    private static Ast last(Items items, String error) {
        if (items.nodes.isEmpty() || items.floor() >= items.nodes.size()) throw new FormulaException(error);
        return items.nodes.remove(items.nodes.size() - 1);
    }

    private static Ast rowOf(List<Ast> items) {
        if (items.size() == 1) return items.get(0);
        return new Ast.Row(new ArrayList<>(items));
    }

    // знак большого оператора и его выражение — одна строка: ∫₀¹ x²
    private static Ast concat(Ast head, Ast tail) {
        if (!(tail instanceof Ast.Row r)) return new Ast.Row(new ArrayList<>(List.of(head, tail)));
        if (r.items().isEmpty()) return head;
        List<Ast> items = new ArrayList<>();
        items.add(head);
        items.addAll(r.items());
        return new Ast.Row(items);
    }

    private static boolean is(RuWords.Tagged t, String payload) {
        return t.tag() == O && t.payload().equals(payload);
    }

    private static boolean isOpen(RuWords.Tagged t) {
        return is(t, "(") || is(t, "[") || is(t, "{")
                || is(t, "\u2016") || is(t, "\u230A") || is(t, "\u2308"); // ‖ ⌊ ⌈
    }

    private static boolean isClose(RuWords.Tagged t) {
        return is(t, ")") || is(t, "]") || is(t, "}")
                || is(t, "\u2016") || is(t, "\u230B") || is(t, "\u2309"); // ‖ ⌋ ⌉
    }

    private static boolean isBoundary(RuWords.Tagged t) {
        return t.tag() == O && BOUNDARIES.contains(t.payload());
    }

    // С чего может начинаться предел: число, переменная или круглая скобка (функция — нет: «интеграл от синус от икс»)
    private static boolean isLimitStart(RuWords.Tagged t) {
        boolean value = (t.tag() == NUM || t.tag() == VAR) && !t.payload().isEmpty();
        return value || isOpen(t) && "(".equals(t.payload());
    }

    // число, переменная, функция либо числительное («в третьей степени»)
    private static boolean isAtom(RuWords.Tagged t) {
        return switch (t.tag()) {
            case NUM, VAR, FUNC, POW -> !t.payload().isEmpty();
            default -> false;
        };
    }

    // «степени», «степень» — после них идёт показатель
    private static boolean isDegreeWord(RuWords.Tagged t) {
        return t.tag() == POW && t.payload().isEmpty();
    }

    private static boolean isPlain(Ast node) {
        return node instanceof Ast.Num || node instanceof Ast.Ident
                || node instanceof Ast.Func || node instanceof Ast.Oper;
    }

    private RuWords.Tagged wordBefore(int i) {
        return i > 0 ? words.get(i - 1) : new RuWords.Tagged("", O, "");
    }

    private static Ast nodeOf(RuWords.Tagged t) {
        return switch (t.tag()) {
            case NUM -> "infty".equals(t.payload())
                    ? new Ast.Oper("\u221E")  // ∞ — не число, а символ
                    : new Ast.Num(t.payload());
            case VAR -> identOf(t.payload());
            case FUNC -> new Ast.Func(t.payload());
            case POW -> new Ast.Num(t.payload());
            default -> throw new IllegalStateException("nodeOf: " + t);
        };
    }

    // переменная: латинская буква, греческая по имени («Gamma») или по начертанию («α» → alpha)
    private static Ast identOf(String payload) {
        String greek = Lexer.GREEK.get(payload);
        if (greek != null) return new Ast.Ident(payload, greek);
        return new Ast.Ident(DictTagger.greekName(payload), payload);
    }
}
