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
     * Большой оператор: int/iint/oint/sum/prod (sub, sup — пределы)
     * и lim (предел только снизу, under = true).
     */
    record BigOp(String unicode, Ast sub, Ast sup, boolean under) implements Ast {}

    /** Надчёркивание/подчёркивание и акценты: bar, vec, hat, tilde, overline. */
    record Accent(String kind, Ast arg) implements Ast {}
}
