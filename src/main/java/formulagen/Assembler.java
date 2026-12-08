package formulagen;

import java.util.ArrayList;
import java.util.List;

import static formulagen.RuWords.Tag.*;

/**
 * Сборщик AST из размеченных слов.
 *
 * Работает по скелету конструкции: находит главную конструкцию (дробь,
 * корень, интеграл, сумма, произведение, предел, степень) и заполняет её
 * аргументы, рекурсивно собирая линейные выражения из NUM/VAR/FUNC/OP.
 */
final class Assembler {

    private final List<RuWords.Tagged> words;
    private int pos;

    private Assembler(List<RuWords.Tagged> words) {
        this.words = words;
    }

    /** Главная точка входа: размеченные слова → AST. */
    static Ast.Row assemble(List<RuWords.Tagged> tagged) {
        Assembler a = new Assembler(stripFillers(tagged));
        if (a.words.isEmpty()) {
            throw new FormulaException("Описание пустое: нет узнаваемых слов");
        }
        Ast node = a.parseConstructOrExpr(0, a.words.size());
        return wrap(node);
    }

    /** Убирает служебные слова-заполнители (O без смысла), оставляя маркеры («числитель», «из», «в», «по»). */
    private static List<RuWords.Tagged> stripFillers(List<RuWords.Tagged> in) {
        List<RuWords.Tagged> out = new ArrayList<>();
        for (RuWords.Tagged t : in) {
            if (t.tag() != O || !t.payload().isEmpty()) out.add(t);
        }
        return out;
    }

    private static Ast.Row wrap(Ast node) {
        if (node instanceof Ast.Row r) return r;
        return new Ast.Row(java.util.List.of(node));
    }

    // --- разбор ---

    /** Разбирает диапазон [from, to): конструкция или линейное выражение. */
    private Ast parseConstructOrExpr(int from, int to) {
        // ищем главную конструкцию в диапазоне
        for (int i = from; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            switch (t.tag()) {
                case FRAC -> {
                    return parseFrac(i, from, to);
                }
                case SQRT, ROOT -> {
                    return parseSqrt(i, from, to);
                }
                case INT -> {
                    return parseInt(i, from, to);
                }
                case SUM, PROD -> {
                    return parseSumProd(i, from, to);
                }
                case LIM -> {
                    return parseLim(i, from, to);
                }
                case POW -> {
                    return parsePow(i, from, to);
                }
                case DIV -> {
                    // «A делить B» — тоже дробь
                    return parseFrac(i, from, to);
                }
                default -> { /* ищем дальше */ }
            }
        }
        // конструкции нет — линейное выражение
        return parseExpr(from, to);
    }

    /** Дробь: [числитель] A знаменатель|к B, или A делить B. */
    private Ast parseFrac(int marker, int from, int to) {
        if (System.getProperty("debug.assembler") != null) {
            System.out.println("parseFrac marker=" + marker + " from=" + from + " to=" + to
                    + " words=" + words);
        }
        int split = -1;
        boolean numeratorFirst = true;
        if (words.get(marker).tag() == DIV) {
            // маркер — само слово «делить»: A делить B
            split = marker;
            numeratorFirst = false;
        } else {
            for (int i = marker + 1; i < to; i++) {
                RuWords.Tagged t = words.get(i);
                if ("знаменатель".equals(t.payload()) && t.tag() == O) {
                    split = i;
                    break;
                }
                // «отношение A к B» — маркер стоит между аргументами
                if (t.tag() == TO && "к".equals(t.payload())) {
                    split = i;
                    numeratorFirst = false;
                    break;
                }
            }
        }
        if (split < 0) {
            throw new FormulaException("В дроби не найдена граница: напишите «… числитель … знаменатель …» или «… к …»");
        }
        int numFrom;
        int numTo;
        if (numeratorFirst) {
            numFrom = marker + 1;
            numTo = split;
        } else {
            numFrom = (words.get(from).tag() == FRAC) ? from + 1 : from;
            numTo = split;
        }
        Ast num = parseConstructOrExpr(numFrom, numTo);
        Ast den = parseConstructOrExpr(split + 1, to);
        return new Ast.Frac(num, den);
    }

    /** Корень: [степени N] из A (для ROOT), «из A» (для SQRT). */
    private Ast parseSqrt(int marker, int from, int to) {
        Ast index = null;
        int argFrom = marker + 1;
        // корень степени N из A: маркер степени (POW), затем число, затем «из»
        for (int i = marker + 1; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            if (t.tag() == POW && i + 1 < to && words.get(i + 1).tag() == NUM) {
                index = new Ast.Num(words.get(i + 1).payload());
                argFrom = i + 2;
                break;
            }
            if ("из".equals(t.payload())) {
                argFrom = i + 1;
                break;
            }
        }
        Ast arg = parseConstructOrExpr(argFrom, to);
        if (index != null) return new Ast.Root(index, arg);
        return new Ast.Sqrt(arg);
    }

    /** Интеграл: [от A до B] [от|по] подынтегральное. */
    private Ast parseInt(int marker, int from, int to) {
        Ast sub = null;
        Ast sup = null;
        int argFrom = marker + 1;
        for (int i = marker + 1; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            if (t.tag() == FROM && i + 1 < to) {
                RuWords.Tagged v = words.get(i + 1);
                if (v.tag() == NUM || v.tag() == VAR) {
                    sub = nodeOf(v);
                    // ищем «до»
                    for (int j = i + 2; j < to; j++) {
                        if (words.get(j).tag() == TO) {
                            if (j + 1 < to && (words.get(j + 1).tag() == NUM || words.get(j + 1).tag() == VAR)) {
                                sup = nodeOf(words.get(j + 1));
                                argFrom = j + 2;
                            }
                            break;
                        }
                    }
                    break;
                }
            }
            if ("из".equals(t.payload()) || "по".equals(t.payload())) {
                argFrom = i + 1;
                break;
            }
        }
        Ast arg = parseConstructOrExpr(argFrom, to);
        Ast sign = "двойной".equals(words.get(marker).payload())
                ? new Ast.BigOp("\u222C", null, null, false)
                : new Ast.BigOp("\u222B", null, null, false);
        Ast script = new Ast.Script(sign, sub, sup);
        // подынтегральное выражение идёт рядом со знаком: ∫₀¹ x² dx
        if (arg instanceof Ast.Row r) {
            java.util.List<Ast> items = new java.util.ArrayList<>();
            items.add(script);
            items.addAll(r.items());
            return new Ast.Row(items);
        }
        return new Ast.Row(java.util.List.of(script, arg));
    }

    /** Сумма/произведение: по V от A до B [от] аргумент. */
    private Ast parseSumProd(int marker, int from, int to) {
        Ast var = null;
        Ast sub = null;
        Ast sup = null;
        int argFrom = marker + 1;
        for (int i = marker + 1; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            if (t.tag() == VAR && var == null && "по".equals(payloadBefore(i))) {
                var = nodeOf(t);
                argFrom = i + 1;
                continue;
            }
            if (t.tag() == FROM) {
                boolean hasNext = i + 1 < to
                        && (words.get(i + 1).tag() == NUM || words.get(i + 1).tag() == VAR);
                if (hasNext && sub == null) {
                    sub = nodeOf(words.get(i + 1));
                    argFrom = i + 2;
                    continue;
                }
                // второй «от» или «от» без числа — начало подынтегрального выражения
                argFrom = i + 1;
                break;
            }
            if (t.tag() == TO && sup == null && i + 1 < to
                    && (words.get(i + 1).tag() == NUM || words.get(i + 1).tag() == VAR)) {
                sup = nodeOf(words.get(i + 1));
                argFrom = i + 2;
                continue;
            }
            if ("из".equals(t.payload())) {
                argFrom = i + 1;
                break;
            }
        }
        Ast arg = parseConstructOrExpr(argFrom, to);
        String sign = words.get(marker).tag() == SUM ? "\u2211" : "\u220F";
        Ast big = new Ast.BigOp(sign, null, null, false);
        Ast script;
        if (var != null && sub != null) {
            // нижний предел: V = A
            Ast.Row low = new Ast.Row(java.util.List.of(var, new Ast.Oper("="), sub));
            script = new Ast.Script(big, low, sup);
        } else {
            script = new Ast.Script(big, sub, sup);
        }
        if (arg instanceof Ast.Row r) {
            java.util.List<Ast> items = new java.util.ArrayList<>();
            items.add(script);
            items.addAll(r.items());
            return new Ast.Row(items);
        }
        return new Ast.Row(java.util.List.of(script, arg));
    }

    private String payloadBefore(int i) {
        return i > 0 ? words.get(i - 1).payload() : "";
    }

    /** Предел: [при V стремится к A] аргумент. */
    private Ast parseLim(int marker, int from, int to) {
        if (System.getProperty("debug.assembler") != null) {
            System.out.println("parseLim marker=" + marker + " from=" + from + " to=" + to);
            for (int i = 0; i < words.size(); i++) {
                System.out.println("   [" + i + "] " + words.get(i));
            }
        }
        // ищем «при» (FROM с payload «при»): всё до него — аргумент, после — условие
        int condAt = -1;
        for (int i = marker + 1; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            if (t.tag() == FROM && "при".equals(t.payload())) {
                condAt = i;
                break;
            }
        }
        if (condAt >= 0) {
            Ast arg = parseConstructOrExpr(marker + 1, condAt);
            // условие: VAR стремится к NUM
            RuWords.Tagged varT = null;
            RuWords.Tagged to2 = null;
            for (int i = condAt + 1; i < to; i++) {
                RuWords.Tagged t = words.get(i);
                if (t.tag() == VAR && varT == null) varT = t;
                if ((t.tag() == NUM || t.tag() == VAR) && t != varT && to2 == null) to2 = t;
            }
            if (varT != null && to2 != null) {
                Ast.Row cond = new Ast.Row(java.util.List.of(
                        nodeOf(varT), new Ast.Oper("\u2192"), nodeOf(to2)));
                return new Ast.BigOp("lim", cond, null, true);
            }
            throw new FormulaException("В пределе не найдено условие: напишите «… при икс стремится к нулю»");
        }
        // иначе: условие после аргумента не найдено — весь хвост аргумент
        Ast arg = parseConstructOrExpr(marker + 1, to);
        return new Ast.BigOp("lim", null, null, true);
    }

    /** Степень: A в квадрате | в кубе | в степени N. */
    private Ast parsePow(int marker, int from, int to) {
        // A — всё до маркера степени (без «в»)
        int argTo = marker;
        if (argTo > from && "в".equals(words.get(argTo - 1).payload())) argTo--;
        Ast base = parseConstructOrExpr(from, argTo);
        RuWords.Tagged powWord = words.get(marker);
        Ast sup;
        if (!powWord.payload().isEmpty()) {
            sup = new Ast.Num(powWord.payload());
        } else {
            // «в степени N»: следующий элемент — число или переменная
            if (marker + 1 < to && (words.get(marker + 1).tag() == NUM || words.get(marker + 1).tag() == VAR)) {
                sup = nodeOf(words.get(marker + 1));
            } else {
                throw new FormulaException("После «степени» не найдено число");
            }
        }
        return new Ast.Script(base, null, sup);
    }

    /** Линейное выражение из NUM/VAR/FUNC/OP в диапазоне [from, to). */
    private Ast parseExpr(int from, int to) {
        List<Ast> items = new ArrayList<>();
        for (int i = from; i < to; i++) {
            RuWords.Tagged t = words.get(i);
            switch (t.tag()) {
                case NUM, VAR -> items.add(nodeOf(t));
                case FUNC -> {
                    items.add(nodeOf(t));
                    // «синус от икс» — применяем функцию к следующему за «от» элементу
                    if (i + 2 < to && words.get(i + 1).tag() == FROM
                            && (words.get(i + 2).tag() == NUM || words.get(i + 2).tag() == VAR)) {
                        items.add(new Ast.Group('(', nodeOf(words.get(i + 2)), ')'));
                        i += 2;
                    }
                }
                case ADD, SUB, MUL, EQ -> items.add(new Ast.Oper(t.payload()));
                case POW -> {
                    // степень внутри линейного выражения: применяем к предыдущему
                    if (!items.isEmpty()) {
                        Ast base = items.remove(items.size() - 1);
                        Ast sup;
                        if (!t.payload().isEmpty()) {
                            sup = new Ast.Num(t.payload());
                        } else if (i + 1 < to && (words.get(i + 1).tag() == NUM || words.get(i + 1).tag() == VAR)) {
                            sup = nodeOf(words.get(++i));
                        } else {
                            throw new FormulaException("После «в степени» не найдено число");
                        }
                        items.add(new Ast.Script(base, null, sup));
                    }
                }
                case FROM, TO -> {
                    // маркер предела: в начале фрагмента пропускаем, в середине — конец выражения
                    if (!items.isEmpty()) {
                        i = to;
                    }
                }
                default -> { /* пропуск */ }
            }
        }
        if (items.isEmpty()) {
            throw new FormulaException("Пустой фрагмент описания (нет чисел, переменных или конструкций)");
        }
        if (items.size() == 1) return items.get(0);
        return new Ast.Row(items);
    }

    private static Ast nodeOf(RuWords.Tagged t) {
        return switch (t.tag()) {
            case NUM -> "infty".equals(t.payload())
                    ? new Ast.Oper("\u221E")  // ∞ — не число, а символ
                    : new Ast.Num(t.payload());
            case VAR -> new Ast.Ident(t.payload(), t.payload());
            case FUNC -> new Ast.Func(t.payload());
            default -> throw new IllegalStateException("nodeOf: " + t);
        };
    }
}
