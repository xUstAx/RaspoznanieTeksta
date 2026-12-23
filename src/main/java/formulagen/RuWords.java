package formulagen;

import java.util.Map;

// роли слов русского описания формулы и словарь «слово -> роль». роли одни и те же
// и для словарного разбора и для нейросети. сам словарь не менять, на нём обучена сеть
public final class RuWords {

    // роль слова в описании
    public enum Tag {
        O,        // ничего (служебное слово)
        FRAC,     // дробь
        SQRT,     // квадратный корень
        ROOT,     // корень n-й степени
        INT,      // интеграл
        SUM,      // сумма
        PROD,     // произведение
        LIM,      // предел
        POW,      // степень («в квадрате», «в степени N»)
        NUM,      // число (payload — цифрами)
        VAR,      // переменная (payload — латинская буква)
        FUNC,     // функция (payload — имя)
        ADD, SUB, MUL, DIV, EQ,  // операции
        FROM, TO  // нижний/верхний предел («от», «до», «при»)
    }

    // слово с ролью
    public record Tagged(String word, Tag tag, String payload) {}

    // русское слово → информация о роли
    public static final Map<String, Tagged> DICT = build();

    private static void d(Map<String, Tagged> m, String w, Tag t, String p) {
        m.put(w, new Tagged(w, t, p));
    }

    private static Map<String, Tagged> build() {
        Map<String, Tagged> m = new java.util.LinkedHashMap<>();

        // --- числа словами ---
        String[] digits = {"ноль", "один", "два", "три", "четыре", "пять", "шесть",
                "семь", "восемь", "девять", "десять", "одиннадцать", "двенадцать",
                "тринадцать", "четырнадцать", "пятнадцать", "шестнадцать",
                "семнадцать", "восемнадцать", "девятнадцать", "двадцать"};
        for (int i = 0; i < digits.length; i++) d(m, digits[i], Tag.NUM, String.valueOf(i));
        String[] tens = {"тридцать", "сорок", "пятьдесят", "шестьдесят",
                "семьдесят", "восемьдесят", "девяносто"};
        for (int i = 0; i < tens.length; i++) d(m, tens[i], Tag.NUM, String.valueOf((i + 3) * 10));
        d(m, "сто", Tag.NUM, "100");
        d(m, "двести", Tag.NUM, "200");
        d(m, "бесконечность", Tag.NUM, "infty");

        // --- падежные формы (родительный и т.п.: «от нуля до единицы») ---
        d(m, "нуля", Tag.NUM, "0");
        d(m, "нулю", Tag.NUM, "0");
        d(m, "нолю", Tag.NUM, "0");
        d(m, "единицы", Tag.NUM, "1");
        d(m, "единице", Tag.NUM, "1");
        d(m, "двух", Tag.NUM, "2");
        d(m, "двум", Tag.NUM, "2");
        d(m, "трех", Tag.NUM, "3");
        d(m, "трем", Tag.NUM, "3");
        d(m, "четырех", Tag.NUM, "4");
        d(m, "четырем", Tag.NUM, "4");
        d(m, "пяти", Tag.NUM, "5");
        d(m, "шести", Tag.NUM, "6");
        d(m, "семи", Tag.NUM, "7");
        d(m, "восьми", Tag.NUM, "8");
        d(m, "девяти", Tag.NUM, "9");
        d(m, "десяти", Tag.NUM, "10");
        d(m, "двадцати", Tag.NUM, "20");
        d(m, "ста", Tag.NUM, "100");
        d(m, "бесконечности", Tag.NUM, "infty");

        // --- переменные (латинские) ---
        d(m, "икс", Tag.VAR, "x");
        d(m, "игрек", Tag.VAR, "y");
        d(m, "зет", Tag.VAR, "z");
        d(m, "а", Tag.VAR, "a");
        d(m, "бэ", Tag.VAR, "b");
        d(m, "це", Tag.VAR, "c");
        d(m, "дэ", Tag.VAR, "d");
        d(m, "эф", Tag.VAR, "f");
        d(m, "ка", Tag.VAR, "k");
        d(m, "эн", Tag.VAR, "n");
        d(m, "эм", Tag.VAR, "m");
        d(m, "тэ", Tag.VAR, "t");
        d(m, "пэ", Tag.VAR, "p");
        d(m, "ку", Tag.VAR, "q");
        d(m, "эр", Tag.VAR, "r");
        d(m, "эс", Tag.VAR, "s");
        d(m, "вэ", Tag.VAR, "v");

        // --- греческие буквы ---
        d(m, "альфа", Tag.VAR, "\u03B1");
        d(m, "бета", Tag.VAR, "\u03B2");
        d(m, "гамма", Tag.VAR, "\u03B3");
        d(m, "дельта", Tag.VAR, "\u03B4");
        d(m, "тета", Tag.VAR, "\u03B8");
        d(m, "лямбда", Tag.VAR, "\u03BB");
        d(m, "мю", Tag.VAR, "\u03BC");
        d(m, "пи", Tag.VAR, "\u03C0");
        d(m, "ро", Tag.VAR, "\u03C1");
        d(m, "сигма", Tag.VAR, "\u03C3");
        d(m, "тау", Tag.VAR, "\u03C4");
        d(m, "фи", Tag.VAR, "\u03C6");
        d(m, "пси", Tag.VAR, "\u03C8");
        d(m, "омега", Tag.VAR, "\u03C9");

        // --- функции ---
        d(m, "синус", Tag.FUNC, "sin");
        d(m, "косинус", Tag.FUNC, "cos");
        d(m, "тангенс", Tag.FUNC, "tan");
        d(m, "котангенс", Tag.FUNC, "cot");
        d(m, "синх", Tag.FUNC, "sinh");
        d(m, "косх", Tag.FUNC, "cosh");
        d(m, "логарифм", Tag.FUNC, "ln");
        d(m, "натуральный", Tag.O, "");
        d(m, "десятичный", Tag.O, "");
        d(m, "лог", Tag.FUNC, "log");
        d(m, "экспонента", Tag.VAR, "e");

        // --- конструкции ---
        d(m, "дробь", Tag.FRAC, "");
        d(m, "отношение", Tag.FRAC, "");
        d(m, "числитель", Tag.O, "числитель");
        d(m, "знаменатель", Tag.O, "знаменатель");
        d(m, "корень", Tag.SQRT, "");
        d(m, "радикал", Tag.SQRT, "");
        d(m, "степень", Tag.O, "степени");
        d(m, "степени", Tag.O, "степени");
        d(m, "интеграл", Tag.INT, "");
        d(m, "сумма", Tag.SUM, "");
        d(m, "произведение", Tag.PROD, "");
        d(m, "предел", Tag.LIM, "");
        d(m, "квадратный", Tag.O, "");
        d(m, "определённый", Tag.O, "");
        d(m, "определенный", Tag.O, "");
        d(m, "двойной", Tag.O, "двойной");
        d(m, "криволинейный", Tag.O, "");

        // --- степени ---
        d(m, "квадрате", Tag.POW, "2");
        d(m, "кубе", Tag.POW, "3");
        d(m, "четвертой", Tag.POW, "4");
        d(m, "пятой", Tag.POW, "5");
        d(m, "степени", Tag.POW, "");   // «в степени N» — N берётся из следующего слова
        d(m, "степень", Tag.POW, "");

        // --- операции ---
        d(m, "плюс", Tag.ADD, "+");
        d(m, "минус", Tag.SUB, "\u2212");
        d(m, "умножить", Tag.MUL, "\u22C5");
        d(m, "умножение", Tag.MUL, "\u22C5");
        d(m, "разделить", Tag.DIV, "/");
        d(m, "делить", Tag.DIV, "/");
        d(m, "делённое", Tag.DIV, "/");
        d(m, "деленное", Tag.DIV, "/");
        d(m, "равно", Tag.EQ, "=");
        d(m, "равна", Tag.EQ, "=");
        d(m, "равный", Tag.EQ, "=");
        d(m, "больше", Tag.O, ">");
        d(m, "меньше", Tag.O, "<");

        // --- маркеры пределов ---
        d(m, "от", Tag.FROM, "");
        d(m, "до", Tag.TO, "");
        d(m, "при", Tag.FROM, "при");
        d(m, "стремится", Tag.TO, "");
        d(m, "стремящемся", Tag.TO, "");
        d(m, "стремящегося", Tag.TO, "");
        d(m, "к", Tag.TO, "к");
        d(m, "по", Tag.O, "по");
        d(m, "на", Tag.O, "на");
        d(m, "из", Tag.O, "из");
        d(m, "в", Tag.O, "в");
        d(m, "и", Tag.O, "");
        d(m, "чему", Tag.O, "");
        d(m, "равна", Tag.EQ, "=");

        // --- вежливые слова-заполнители (обучают сеть игнорировать их) ---
        for (String w : new String[]{"найти", "вычислить", "взять", "пожалуйста",
                "вычислить", "чему", "итак", "выражение", "формула", "получить"}) {
            d(m, w, Tag.O, "");
        }

        return Map.copyOf(m);
    }

    // приводит слово к словарной форме: нижний регистр, без «ё»
    public static String normalize(String word) {
        return word.toLowerCase().replace('ё', 'е').replaceAll("[^а-яa-z-]", "");
    }

    private RuWords() {}
}
