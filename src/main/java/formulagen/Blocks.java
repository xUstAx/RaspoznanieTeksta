package formulagen;

import java.util.ArrayList;
import java.util.List;

// перевод формулы в блоки и обратно, мост между деревом и правой панелью
//
// в обе стороны без потерь: из формулы получаются блоки, из блоков снова та же
// формула. листья (числа, буквы, знаки) идут в текстовые поля, конструкции побольше
// становятся отдельными блоками. интеграл, сумма и предел забирают остаток строки
// себе в выражение, так же как русский разбор
final class Blocks {

    private Blocks() {}

    // пустой корневой слот — «вся формула»
    static Block.Slot empty() {
        Block.Slot root = new Block.Slot("формула");
        root.items.add(Block.text(""));
        return root;
    }

    // формула → блоки
    static Block.Slot of(Ast.Row formula) {
        Block.Slot root = new Block.Slot("формула");
        fill(root, row(formula.items()));
        return root;
    }

    // блоки → формула
    static Ast.Row formula(Block.Slot root) {
        return new Ast.Row(nodes(root));
    }

    // --- блоки → формула ---

    // AST-узлы содержимого слота: строки раскрываются, пустой текст пропускается
    private static List<Ast> nodes(Block.Slot slot) {
        List<Ast> out = new ArrayList<>();
        for (Block b : slot.items) {
            Ast node = ast(b);
            if (node instanceof Ast.Row r) out.addAll(r.items());
            else out.add(node);
        }
        return out;
    }

    private static Ast ast(Block b) {
        return switch (b.kind) {
            case TEXT -> b.text.isBlank() ? new Ast.Row(List.of()) : Parser.parse(b.text);
            case FRAC -> new Ast.Frac(arg(b, 0), arg(b, 1));
            case SQRT -> new Ast.Sqrt(arg(b, 0));
            case ROOT -> new Ast.Root(arg(b, 0), arg(b, 1));
            case POWER -> new Ast.Script(base(b), null, arg(b, 1));
            case INDEX -> new Ast.Script(base(b), arg(b, 1), null);
            case POWER_INDEX -> new Ast.Script(base(b), arg(b, 2), arg(b, 1));
            case INTEGRAL, SUM, PROD -> bigOp(b);
            case LIM -> lim(b);
            case BRACKETS -> new Ast.Group(b.open, arg(b, 0), b.close);
            case ACCENT -> new Ast.Accent(b.variant, arg(b, 0));
            case FUNCTION -> call(b);
            case MATRIX, CASES -> matrix(b);
            case DERIV -> new Ast.Script(base(b), null, Ast.primeMarks(Integer.parseInt(b.variant)));
        };
    }

    // функция: имя, основание (индекс) и аргумент в скобках — sin(x), log_2(x)
    private static Ast call(Block b) {
        String name = plain(b.slots.get(0));
        if (name.isEmpty()) return new Ast.Group('(', arg(b, 2), ')');
        if (!Lexer.FUNCS.containsKey(name)) {
            throw new FormulaException("Неизвестная функция «" + name + "» — впишите имя из списка: "
                    + String.join(", ", "sin", "cos", "tan", "exp", "ln", "log"));
        }
        Ast head = new Ast.Func(name);
        String base = plain(b.slots.get(1));
        if (!base.isEmpty()) head = new Ast.Script(head, Parser.parse(base), null);
        return new Ast.Row(new ArrayList<>(List.of(head, new Ast.Group('(', arg(b, 2), ')'))));
    }

    // текст простого поля (в нём не бывает блоков) без краевых пробелов
    private static String plain(Block.Slot slot) {
        StringBuilder sb = new StringBuilder();
        for (Block item : slot.items) sb.append(item.text).append(' ');
        return sb.toString().trim();
    }

    // матрица: клетки по строкам; запятая и точка с запятой, набранные в клетке, ничего не значат
    private static Ast matrix(Block b) {
        List<List<Ast>> rows = new ArrayList<>();
        for (int r = 0; r < b.rows; r++) {
            List<Ast> row = new ArrayList<>();
            for (int c = 0; c < b.cols; c++) {
                List<Ast> cell = new ArrayList<>(nodes(b.slots.get(r * b.cols + c)));
                cell.removeIf(n -> n instanceof Ast.Oper op && (",".equals(op.unicode()) || ";".equals(op.unicode())));
                row.add(cell.size() == 1 ? cell.get(0) : new Ast.Row(cell));
            }
            rows.add(row);
        }
        return Ast.matrix(rows, b.open, b.close);
    }

    // содержимое слота: пустое — пустая строка, один элемент — сам элемент, иначе строка
    private static Ast arg(Block b, int index) {
        List<Ast> nodes = nodes(b.slots.get(index));
        return nodes.size() == 1 ? nodes.get(0) : new Ast.Row(nodes);
    }

    // основание степени: из нескольких элементов — в скобках, иначе показатель
    // относится к последнему; пустое — пустые скобки, как в записи ()_{i}
    // (Word показывает на их месте поле-заглушку)
    private static Ast base(Block b) {
        Ast base = arg(b, 0);
        if (Ast.isBlank(base)) return new Ast.Group('(', new Ast.Row(List.of()), ')');
        return base instanceof Ast.Row r && r.items().size() > 1 ? new Ast.Group('(', base, ')') : base;
    }

    // интеграл, сумма, произведение: знак с пределами, затем выражение
    private static Ast bigOp(Block b) {
        boolean integral = b.kind == Block.Kind.INTEGRAL;
        boolean filledVar = !integral && filled(arg(b, 0));
        Ast lower = arg(b, integral ? 0 : 1);
        Ast upper = arg(b, integral ? 1 : 2);
        if (filledVar && filled(lower)) {
            lower = new Ast.Row(new ArrayList<>(List.of(arg(b, 0), new Ast.Oper("="), lower)));
        }
        Ast sign = new Ast.BigOp(b.variant, null, null, false);
        Ast head = !filled(lower) && !filled(upper) ? sign
                : new Ast.Script(sign, filled(lower) ? lower : null, filled(upper) ? upper : null);
        return concat(head, arg(b, b.slots.size() - 1));
    }

    // условие снизу: «переменная → значение» у предела; у максимума, минимума,
    // супремума и инфимума условие может быть и без стрелки. затем выражение
    private static Ast lim(Block b) {
        Ast variable = arg(b, 1);
        Ast value = arg(b, 2);
        Ast cond;
        if (!filled(variable) && !filled(value)) {
            cond = null;
        } else if (filled(variable) && filled(value)) {
            cond = new Ast.Row(new ArrayList<>(List.of(variable, new Ast.Oper("\u2192"), value)));
        } else {
            cond = filled(variable) ? variable : value;
        }
        return concat(new Ast.BigOp(b.variant.isEmpty() ? "lim" : b.variant, cond, null, true), arg(b, 0));
    }

    // слот с содержимым (пустая строка — это пустой слот)
    private static boolean filled(Ast node) {
        return !(node instanceof Ast.Row r && r.items().isEmpty());
    }

    private static Ast concat(Ast head, Ast tail) {
        List<Ast> items = new ArrayList<>();
        items.add(head);
        if (tail instanceof Ast.Row r) items.addAll(r.items());
        else items.add(tail);
        return new Ast.Row(items);
    }

    // --- формула → блоки ---

    // последовательность блоков по элементам строки: листья накапливаются в текст, конструкции — отдельные блоки
    private static List<Block> row(List<Ast> items) {
        List<Ast> flat = Ast.flatten(items);
        List<Block> out = new ArrayList<>();
        List<Ast> leaves = new ArrayList<>();
        for (int k = 0; k < flat.size(); k++) {
            Ast item = flat.get(k);
            if (SynGen.isLeaf(item)) {
                leaves.add(item);
                continue;
            }
            flush(out, leaves);
            if (k + 1 < flat.size() && isCall(item, flat.get(k + 1))) { // sin(x), log_2(x) — один блок
                out.add(callBlock(item, (Ast.Group) flat.get(k + 1)));
                k++;
                continue;
            }
            if (RuGen.isBigOp(item)) { // выражение большого оператора — остаток строки
                out.add(bigBlock(item, flat.subList(k + 1, flat.size())));
                break;
            }
            out.add(nodeBlock(item));
        }
        flush(out, leaves);
        return Block.normalized(out);
    }

    // пустое основание: пустые скобки в записи — ()_{i}, ()^{2}
    private static boolean blankBase(Ast base) {
        return base instanceof Ast.Group g && g.open() == '(' && Ast.isBlank(g.inner());
    }

    // имя функции с непустым индексом-основанием (log₂) и сразу за ним аргумент в круглых скобках — один блок функции
    private static boolean isCall(Ast head, Ast next) {
        if (!(next instanceof Ast.Group g) || g.open() != '(') return false;
        if (head instanceof Ast.Func) return true;
        return head instanceof Ast.Script s && s.base() instanceof Ast.Func
                && s.sup() == null && !Ast.isBlank(s.sub()) && leavesOnly(s.sub());
    }

    // только листья (буквы, цифры, знаки): такое основание помещается в текстовое поле
    private static boolean leavesOnly(Ast node) {
        return Ast.items(node).stream().allMatch(SynGen::isLeaf);
    }

    private static Block callBlock(Ast head, Ast.Group args) {
        String name;
        String base = "";
        if (head instanceof Ast.Script s) {
            name = ((Ast.Func) s.base()).name();
            base = SynGen.row(Ast.items(s.sub()));
        } else {
            name = ((Ast.Func) head).name();
        }
        Block b = Block.construct(Block.Kind.FUNCTION, base.isEmpty() ? name : name + "|" + base);
        fill(b.slots.get(2), slotOf(args.inner()));
        return b;
    }

    // содержимое слота по AST-узлу: строка элементов или один узел
    private static List<Block> slotOf(Ast node) {
        List<Ast> items = Ast.items(node);
        if (items.size() == 1 && SynGen.isLeaf(items.get(0))) {
            return List.of(Block.text(SynGen.leaf(items.get(0))));
        }
        return row(items);
    }

    // заполняет слот блоками вместо стартового пустого поля
    private static void fill(Block.Slot slot, List<Block> items) {
        slot.items.clear();
        slot.items.addAll(items);
    }

    private static void flush(List<Block> out, List<Ast> leaves) {
        if (!leaves.isEmpty()) out.add(Block.text(SynGen.row(leaves)));
        leaves.clear();
    }

    // блок конструкции по её узлу
    private static Block nodeBlock(Ast item) {
        return switch (item) {
            case Ast.Frac f -> {
                Block b = Block.construct(Block.Kind.FRAC, "");
                fill(b.slots.get(0), slotOf(f.num()));
                fill(b.slots.get(1), slotOf(f.den()));
                yield b;
            }
            case Ast.Sqrt s -> {
                Block b = Block.construct(Block.Kind.SQRT, "");
                fill(b.slots.get(0), slotOf(s.arg()));
                yield b;
            }
            case Ast.Root r -> {
                Block b = Block.construct(Block.Kind.ROOT, "");
                fill(b.slots.get(0), slotOf(r.index()));
                fill(b.slots.get(1), slotOf(r.arg()));
                yield b;
            }
            // производная штрихом — свой блок, а не «Степень» с штрихом в показателе
            case Ast.Script s when s.sub() == null && Ast.primes(s.sup()) > 0 -> {
                Ast base = s.base();
                // скобки вокруг одного выражения под штрихом ничего не значат: (x²)′ это x²′
                List<Ast> inner = base instanceof Ast.Group g && g.open() == '(' ? Ast.items(g.inner()) : List.of();
                if (inner.size() == 1 && !SynGen.isLeaf(inner.get(0))) base = inner.get(0);
                Block b = Block.construct(Block.Kind.DERIV, String.valueOf(Ast.primes(s.sup())));
                fill(b.slots.get(0), blankBase(base) ? List.of(Block.text("")) : slotOf(base));
                yield b;
            }
            case Ast.Script s when !(s.base() instanceof Ast.BigOp) -> {
                boolean sup = s.sup() != null;
                boolean sub = s.sub() != null;
                Block.Kind kind = sup ? (sub ? Block.Kind.POWER_INDEX : Block.Kind.POWER) : Block.Kind.INDEX;
                Block b = Block.construct(kind, "");
                // пустое основание в записи — пустые скобки ()_{i}: в блоке это пустое поле
                fill(b.slots.get(0), blankBase(s.base()) ? List.of(Block.text("")) : slotOf(s.base()));
                if (kind == Block.Kind.POWER_INDEX) {
                    fill(b.slots.get(1), slotOf(s.sup()));
                    fill(b.slots.get(2), slotOf(s.sub()));
                } else {
                    fill(b.slots.get(1), slotOf(sup ? s.sup() : s.sub()));
                }
                yield b;
            }
            case Ast.Group g -> {
                Block b = Block.construct(Block.Kind.BRACKETS, "" + g.open() + g.close());
                fill(b.slots.get(0), slotOf(g.inner()));
                yield b;
            }
            case Ast.Accent a -> {
                Block b = Block.construct(Block.Kind.ACCENT, a.kind());
                Ast arg = a.arg();
                // круглые скобки под акцентом ничего не значат: черта идёт над их содержимым
                if (arg instanceof Ast.Group g && g.open() == '(') arg = g.inner();
                fill(b.slots.get(0), slotOf(arg));
                yield b;
            }
            case Ast.Matrix m -> {
                if (m.rows().isEmpty() || m.rows().get(0).isEmpty()) yield Block.text("");
                Block b = Block.matrix(m.rows().size(), m.rows().get(0).size(), Ast.matrixName(m.open(), m.close()));
                int index = 0;
                for (List<Ast> row : m.rows()) {
                    for (Ast cell : row) fill(b.slots.get(index++), slotOf(cell));
                }
                yield b;
            }
            default -> throw new IllegalStateException("Неизвестный узел AST: " + item.getClass());
        };
    }

    // большой оператор со своими пределами; rest — элементы строки после него (его выражение)
    private static Block bigBlock(Ast item, List<Ast> rest) {
        Ast.Limits limits = Ast.limitsOf(item);
        Ast.BigOp big = limits.sign();
        Ast lower = limits.lower();
        Ast upper = limits.upper();
        if (big.under()) { // предел, максимум, минимум: условие «икс → ноль» либо произвольная запись
            Block b = Block.construct(Block.Kind.LIM, "lim".equals(big.unicode()) ? "" : big.unicode());
            fill(b.slots.get(0), row(rest));
            List<Ast> cond = Ast.items(lower);
            int arrow = -1;
            for (int i = 0; i < cond.size(); i++) {
                if (cond.get(i) instanceof Ast.Oper op && "\u2192".equals(op.unicode())) arrow = i;
            }
            if (arrow >= 0) {
                fill(b.slots.get(1), row(cond.subList(0, arrow)));
                fill(b.slots.get(2), row(cond.subList(arrow + 1, cond.size())));
            } else {
                fill(b.slots.get(2), slotOf(lower));
            }
            return b;
        }
        Block.Kind kind = switch (big.unicode()) {
            case "\u2211", "\u222A", "\u2229" -> Block.Kind.SUM;   // ∑ ∪ ∩
            case "\u220F", "\u2210" -> Block.Kind.PROD;            // ∏ ∐
            default -> Block.Kind.INTEGRAL;
        };
        Block b = Block.construct(kind, big.unicode());
        int first = kind == Block.Kind.INTEGRAL ? 0 : 1;
        if (lower != null) {
            List<Ast> low = Ast.items(lower);
            // нижний предел суммы «по эн от один»: n = 1
            if (first == 1 && low.size() == 3 && low.get(0) instanceof Ast.Ident
                    && low.get(1) instanceof Ast.Oper op && "=".equals(op.unicode())) {
                fill(b.slots.get(0), slotOf(low.get(0)));
                low = List.of(low.get(2));
            }
            fill(b.slots.get(first), row(low));
        }
        if (upper != null) fill(b.slots.get(first + 1), slotOf(upper));
        fill(b.slots.get(first + 2), row(rest));
        return b;
    }
}
