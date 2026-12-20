package formulagen;

import java.util.List;

/**
 * Узлы абстрактного синтаксического дерева формулы.
 * Каждый узел — одна конструкция текстового описания.
 */
public sealed interface Ast {

    /** Последовательность элементов (строка формулы или тело в скобках). */
    record Row(List<Ast> items) implements Ast {}

    /** Число: 2, 3.14, 10. */
    record Num(String text) implements Ast {}

    /** Переменная или греческая буква: x, alpha, Gamma. */
    record Ident(String name, String unicode) implements Ast {}

    /** Имя функции, пишется прямым начертанием: sin, cos, ln. */
    record Func(String name) implements Ast {}

    /** Оператор или знак отношения: +, −, =, ≤, →. */
    record Oper(String unicode) implements Ast {}

    /** Дробь: frac{a}{b} и результат a/b. */
    record Frac(Ast num, Ast den) implements Ast {}

    /** Квадратный корень: sqrt{x}. */
    record Sqrt(Ast arg) implements Ast {}

    /** Корень степени n: root{n}{x}. */
    record Root(Ast index, Ast arg) implements Ast {}

    /** Выражение в скобках: (…), […], {…}. */
    record Group(char open, Ast inner, char close) implements Ast {}

    /** Основание с нижним и/или верхним индексом (любой может быть null). */
    record Script(Ast base, Ast sub, Ast sup) implements Ast {}

    /**
     * Большой оператор: интегралы, суммы и произведения (sub, sup — пределы сбоку)
     * и операции с условием снизу — lim, max, min, sup, inf (under = true,
     * в unicode лежит само имя операции).
     */
    record BigOp(String unicode, Ast sub, Ast sup, boolean under) implements Ast {}

    /**
     * Значок над буквой или выражением: bar, vec, hat, tilde, dot, ddot, ddot,
     * acute, grave, check, breve.
     */
    record Accent(String kind, Ast arg) implements Ast {}

    /**
     * Матрица или определитель: строки ячеек в паре скобок open…close
     * (open == 0 — без скобок). Пустая клетка — пустая строка {@link Row}.
     */
    record Matrix(List<List<Ast>> rows, char open, char close) implements Ast {}

    /** Вид скобок матрицы → имя окружения в записи (pmatrix, bmatrix, …). */
    static String matrixName(char open, char close) {
        return switch (open) {
            case '(' -> "pmatrix";
            case '[' -> "bmatrix";
            case '{' -> "Bmatrix";
            case '|' -> "vmatrix";
            default -> "matrix";
        };
    }

    /**
     * Матрица с выровненными строками: короткие строки дополняются пустыми
     * клетками, клетка из одного элемента хранится самим элементом.
     */
    static Ast.Matrix matrix(List<List<Ast>> rows, char open, char close) {
        int cols = rows.stream().mapToInt(List::size).max().orElse(0);
        List<List<Ast>> out = new java.util.ArrayList<>();
        for (List<Ast> row : rows) {
            List<Ast> cells = new java.util.ArrayList<>();
            for (Ast cell : row) {
                if (cell instanceof Row r) {
                    cells.add(r.items().size() == 1 ? r.items().get(0) : new Row(List.copyOf(r.items())));
                } else {
                    cells.add(cell);
                }
            }
            while (cells.size() < cols) cells.add(new Row(List.of()));
            out.add(List.copyOf(cells));
        }
        return new Ast.Matrix(List.copyOf(out), open, close);
    }

    /** Пуста ли формула: в ней нет ни одного элемента (пустые поля блоков не в счёт — дробь с пустыми полями уже формула). */
    static boolean isBlank(Ast node) {
        return node instanceof Row r && r.items().stream().allMatch(Ast::isBlank);
    }
}
