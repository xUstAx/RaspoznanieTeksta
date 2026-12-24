package formulagen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

// узлы дерева формулы, каждая конструкция описания это отдельный узел. из одного
// дерева получатся всё остальное: запись для Word, LaTeX для картинки, компактный
// синтаксис и русское описание. тут же всякие мелкие помощники которые этим
// генераторам нужны вместе
public sealed interface Ast {

    // строка элементов — вся формула или то что в скобках
    record Row(List<Ast> items) implements Ast {}

    // число: 2, 3.14
    record Num(String text) implements Ast {}

    // буква: латинская по имени, греческая по имени (alpha) или по начертанию (α)
    record Ident(String name, String unicode) implements Ast {}

    // имя функции, прямым начертанием: sin, cos, ln
    record Func(String name) implements Ast {}

    // знак: +, −, =, ≤, →
    record Oper(String unicode) implements Ast {}

    // дробь
    record Frac(Ast num, Ast den) implements Ast {}

    // квадратный корень
    record Sqrt(Ast arg) implements Ast {}

    // корень степени n
    record Root(Ast index, Ast arg) implements Ast {}

    // выражение в скобках: (…), […], {…}
    record Group(char open, Ast inner, char close) implements Ast {}

    // основание с индексами. sub/sup могут быть null
    record Script(Ast base, Ast sub, Ast sup) implements Ast {}

    // большой оператор. интегралы, суммы и произведения — с пределами сбоку
    // (sub, sup). under = true у lim, max, min, sup и inf: условие идёт под
    // знаком и лежит в sub, а в unicode — само имя операции
    record BigOp(String unicode, Ast sub, Ast sup, boolean under) implements Ast {}

    // значок над буквой или выражением: bar, vec, hat, tilde, dot, ddot, ddot, acute, grave, check, breve
    record Accent(String kind, Ast arg) implements Ast {}

    // матрица: строки клеток в скобках open…close. open == 0 — без скобок. пустая клетка — пустая строка
    record Matrix(List<List<Ast>> rows, char open, char close) implements Ast {}

    // большой оператор вместе со своими пределами
    record Limits(BigOp sign, Ast lower, Ast upper) {}

    // вид скобок матрицы → имя окружения в записи (pmatrix, bmatrix, …). одна
    // скобка слева и ничего справа (close == 0) — это система уравнений или совокупность
    static String matrixName(char open, char close) {
        return switch (open) {
            case '(' -> "pmatrix";
            case '[' -> close == 0 ? "bcases" : "bmatrix";
            case '{' -> close == 0 ? "cases" : "Bmatrix";
            case '|' -> "vmatrix";
            default -> "matrix";
        };
    }

    // сколько штрихов в верхнем индексе (f′, f″), если там только они; 0 — обычная степень
    static int primes(Ast sup) {
        List<Ast> items = items(sup);
        if (items.isEmpty() || items.size() > 3) return 0;
        for (Ast item : items) {
            if (!(item instanceof Oper op && "\u2032".equals(op.unicode()))) return 0;
        }
        return items.size();
    }

    // верхний индекс из n штрихов — производная n-го порядка
    static Ast primeMarks(int count) {
        List<Oper> marks = new ArrayList<>();
        for (int i = 0; i < count; i++) marks.add(new Oper("\u2032"));
        return count == 1 ? marks.get(0) : new Row(List.copyOf(marks));
    }

    // матрица с выровненными строками: короткие строки дополняются пустыми
    // клетками, клетка из одного элемента хранится самим элементом
    static Ast.Matrix matrix(List<List<Ast>> rows, char open, char close) {
        int cols = rows.stream().mapToInt(List::size).max().orElse(0);
        List<List<Ast>> out = new ArrayList<>();
        for (List<Ast> row : rows) {
            List<Ast> cells = new ArrayList<>();
            for (Ast cell : row) {
                // клетка из одного элемента хранится самим элементом
                cells.add(cell instanceof Row r
                        ? (r.items().size() == 1 ? r.items().get(0) : new Row(List.copyOf(r.items()))) : cell);
            }
            while (cells.size() < cols) cells.add(new Row(List.of()));
            out.add(List.copyOf(cells));
        }
        return new Matrix(List.copyOf(out), open, close);
    }

    // пуста ли формула: нет ни одного элемента. дробь с пустыми полями — уже формула
    static boolean isBlank(Ast node) {
        return node instanceof Row r && r.items().stream().allMatch(Ast::isBlank);
    }

    // элементы строки в один список: вложенные строки раскрываются
    static List<Ast> flatten(List<Ast> items) {
        List<Ast> out = new ArrayList<>();
        for (Ast item : items) {
            if (item instanceof Row r) out.addAll(flatten(r.items()));
            else out.add(item);
        }
        return out;
    }

    // элементы узла-строки; одиночный узел — список из него, пустой аргумент — пустой список
    static List<Ast> items(Ast node) {
        if (node == null) return List.of();
        return node instanceof Row r ? r.items() : List.of(node);
    }

    // большой оператор со своими пределами — сам по себе или обёрнутый в индексы
    static Limits limitsOf(Ast node) {
        if (node instanceof Script s && s.base() instanceof BigOp sign) return new Limits(sign, s.sub(), s.sup());
        BigOp sign = (BigOp) node;
        return new Limits(sign, sign.sub(), sign.sup());
    }

    // текст матрицы: клетки через cellSep, строки через rowSep; клетку превращает в текст cell
    static String grid(Matrix m, String rowSep, String cellSep, Function<Ast, String> cell) {
        StringBuilder out = new StringBuilder();
        String betweenRows = "";
        for (List<Ast> row : m.rows()) {
            StringBuilder line = new StringBuilder();
            for (int c = 0; c < row.size(); c++) {
                line.append(c > 0 ? cellSep : "").append(cell.apply(row.get(c)));
            }
            out.append(betweenRows).append(line);
            betweenRows = rowSep;
        }
        return out.toString();
    }
}
