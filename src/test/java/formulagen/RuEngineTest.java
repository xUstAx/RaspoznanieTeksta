package formulagen;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// проверки разбора русских описаний (словарный режим).
// Формулы сверяем с записью в компактном синтаксисе — после канонического
// приведения через модель блоков; часть проверок — по MathML
class RuEngineTest {

    private static String mathMlOf(String description) {
        RuEngine engine = new RuEngine();
        engine.setUseNn(false); // словарный режим — детерминированный
        return MathMlGen.toMathMl(engine.parse(description));
    }

    private static void assertHas(String description, String... substrings) {
        String mml = mathMlOf(description);
        assertDoesNotThrow(() -> new java.io.ByteArrayInputStream(mml.getBytes()));
        for (String s : substrings) {
            assertTrue(mml.contains(s), "в MathML для «" + description + "» нет «" + s + "»: " + mml);
        }
    }

    // русское описание даёт ту же формулу, что и запись в синтаксисе
    private static void assertSameFormula(String syntax, String description) {
        assertEquals(RoundTripTest.canon(Parser.parse(syntax)), RoundTripTest.canon(russian(description)),
                "не та формула для «" + description + "»");
    }

    private static Ast.Row russian(String description) {
        RuEngine engine = new RuEngine();
        engine.setUseNn(false);
        return engine.parse(description);
    }

    // сеть обучена на словаре RuWords: число слов и ролей менять нельзя, иначе сохранённая модель не загрузится
    @Test
    void словарь_для_сети_не_меняется() {
        assertEquals(19, RuWords.Tag.values().length);
        assertEquals(148, RuWords.DICT.size());
    }

    @Test
    void дробь_через_числитель_знаменатель() {
        assertHas("дробь числитель икс плюс один знаменатель икс минус один",
                "<mfrac>", "<mn>1</mn>");
    }

    @Test
    void дробь_через_отношение() {
        assertHas("отношение игрек к зет", "<mfrac>");
    }

    @Test
    void корень() {
        assertHas("корень из икс", "<msqrt>");
    }

    @Test
    void корень_степени_три() {
        assertHas("корень степени три из икс", "<mroot>");
        assertSameFormula("root{3}{x}", "корень третьей степени из икс");
        assertSameFormula("root{3}{x}", "корень третей степени из икс");
    }

    @Test
    void интеграл_с_пределами() {
        assertHas("интеграл от нуля до единицы от икс в квадрате",
                "<msubsup>", "\u222B", "<msup>");
        assertSameFormula("int x^2 dx", "интеграл от икс в квадрате дэ икс");
        assertSameFormula("oint_C F ds", "криволинейный интеграл от C от F дэ эс");
    }

    @Test
    void сумма() {
        assertHas("сумма по эн от один до десять от икс", "\u2211", "<msubsup>");
        assertSameFormula("sum_{n=1}^{10} n", "сумма по эн от один до десять от эн");
        // границы числом в падеже
        assertSameFormula("sum_{n=1}^{10} n^2", "сумма по эн от одного до десяти от эн в квадрате");
        assertSameFormula("sum_{1}^{10} n", "сумма от одного до десяти от эн");
        assertSameFormula("lim_{n to 1} n", "предел эн при эн стремится к одному");
    }

    @Test
    void латиница_слитно_режется_как_в_синтаксисе() {
        assertSameFormula("sqrt{b^2 - 4ac}", "корень из бэ в квадрате минус 4ac");
        assertSameFormula("int_0^1 x^2 dx", "интеграл от нуля до единицы от икс в квадрате dx");
        assertSameFormula("sin(x) + alpha", "sin(x) + alpha");
    }

    @Test
    void незнакомые_слова_перечисляются() {
        RuEngine engine = new RuEngine();
        engine.setUseNn(false);
        // слово пропущено — формула собрана из остальных, и это видно
        assertEquals(RoundTripTest.canon(Parser.parse("sqrt{x}")),
                RoundTripTest.canon(engine.parse("корень кубический из икс")));
        assertEquals(List.of("кубический"), engine.skippedWords());
        assertEquals(RoundTripTest.canon(Parser.parse("sqrt{x}")),
                RoundTripTest.canon(engine.parse("корень из икс")));
        assertTrue(engine.skippedWords().isEmpty(), "знакомые слова не должны попадать в пропущенные");
    }

    @Test
    void предел() {
        assertHas("предел синус от икс делить на икс при икс стремится к нулю",
                "<munder>", "lim");
        // выражение под пределом не теряется
        assertSameFormula("lim_{x to 0} sin(x)", "предел синус от икс при икс стремится к нулю");
        assertSameFormula("lim_{x to 0} frac{sin(x)}{x}", "предел синус от икс делить на икс при икс стремится к нулю");
    }

    @Test
    void степень_в_квадрате() {
        assertHas("икс в квадрате", "<msup>", "<mn>2</mn>");
    }

    @Test
    void степень_в_степени_n() {
        assertHas("икс в степени пять", "<msup>", "<mn>5</mn>");
        assertSameFormula("x^n", "икс в степени эн");
        assertSameFormula("x^3", "икс в третьей степени");
    }

    @Test
    void линейное_выражение() {
        assertHas("икс плюс игрек минус три", "<mo>+</mo>", "<mo>\u2212");
    }

    @Test
    void бесконечность_числом() {
        assertHas("интеграл от нуля до бесконечности от икс", "\u221E");
    }

    // --- описание словами: целые формулы ---

    @Test
    void пример_пользователя_корень_и_деление() {
        String expected = "frac{root{3}{(x-b)^2}}{x-2}";
        assertSameFormula(expected, "корень третьей степени из x-b в квадрате, это разделить на x-2");
        assertSameFormula(expected, "корень третей степени из x-b в квадрате это разделить на x-2");
    }

    @Test
    void формула_корней_квадратного_уравнения() {
        assertSameFormula("frac{-b pm sqrt{b^2 - 4ac}}{2a}",
                "минус бэ \u00B1 корень из бэ в квадрате минус четыре а це, это разделить на два а");
    }

    @Test
    void запятая_заканчивает_аргумент_конструкции() {
        assertSameFormula("sqrt{x + 1}", "корень из икс плюс один");
        assertSameFormula("sqrt{x} + 1", "корень из икс, плюс один");
        assertSameFormula("int_0^1 x^2", "интеграл от нуля до единицы от икс в квадрате");
        assertSameFormula("frac{int_0^1 x^2}{2}", "интеграл от нуля до единицы от икс в квадрате, это разделить на два");
        assertSameFormula("x + y^2", "икс плюс, игрек в квадрате"); // запятая останавливает и основание степени
    }

    @Test
    void перед_конструкцией_ничего_не_теряется() {
        assertSameFormula("x + sqrt{y}", "икс плюс корень из игрек");
        assertSameFormula("2 cdot int_0^1 x", "два умножить интеграл от нуля до единицы от икс");
    }

    @Test
    void степень_относится_к_последнему_выражению() {
        assertSameFormula("x^2 + y^2 = z^2", "икс в квадрате плюс игрек в квадрате равно зет в квадрате");
        assertSameFormula("2x^2 + 3x", "два икс в квадрате плюс три икс");
        assertSameFormula("(x+1)^2", "икс плюс один в квадрате");
        assertSameFormula("(x+1)^2 + 1", "(икс плюс один) в квадрате плюс один");
        assertSameFormula("x + y^2", "икс плюс (игрек в квадрате)");
    }

    @Test
    void латинские_буквы_и_цифры_прямо_в_тексте() {
        assertSameFormula("x + 2", "x плюс 2");
        assertSameFormula("x - 2", "x-2");
        assertSameFormula("2x + 1 = 0", "2x плюс 1 равно 0");
        assertSameFormula("alpha + pi", "alpha + пи");
        assertSameFormula("Gamma + 3.5", "Gamma + 3,5");
    }

    @Test
    void скобки_индексы_акценты_модуль_функции() {
        assertSameFormula("(x+1) cdot 2", "(икс плюс один) умножить на два");
        assertSameFormula("[x+y]", "[икс плюс игрек]");
        assertSameFormula("x_1", "икс с индексом один");
        assertSameFormula("x_1^2", "икс с индексом один в квадрате");
        assertSameFormula("bar{x}", "икс с чертой");
        assertSameFormula("vec{x+y}", "(икс плюс игрек) с вектором");
        assertSameFormula("hat{x}", "икс с шляпкой");
        assertSameFormula("abs{x+1}", "модуль икс плюс один");
        assertSameFormula("sin(x)", "синус от икс");
        assertSameFormula("sin(x+1)", "синус от (икс плюс один)");
        assertSameFormula("f(x)", "эф (икс)");
    }

    @Test
    void знаки_написанные_символом() {
        assertSameFormula("x <= 2", "икс \u2264 два");
        assertSameFormula("x >= 1", "x \u2265 1");
        assertSameFormula("x ne 0", "x \u2260 0");
        assertSameFormula("alpha -> infty", "альфа \u2192 бесконечность");
        assertSameFormula("x > y", "икс больше игрек");
    }

    @Test
    void вложенные_дробь_и_предел_без_скобок() {
        assertSameFormula("frac{frac{a}{b}}{c}", "дробь числитель дробь числитель а знаменатель бэ знаменатель це");
        assertSameFormula("frac{lim_{x to 0} x}{2}", "дробь числитель предел икс при икс стремится к нулю знаменатель два");
        assertSameFormula("lim_{x to 0} lim_{y to 0} x + y",
                "предел предел икс плюс игрек при игрек стремится к нулю при икс стремится к нулю");
    }

    @Test
    void знаки_и_скобки_считаются_знакомыми() {
        // иначе в нейрорежиме их роль угадывает сеть и теряется граница «, это»
        for (String w : new String[]{",", ";", "(", ")", "[", "]", "{", "}", "<", ">", "<=", ">=",
                "\u2264", "\u2265", "\u2260", "\u2248", "\u2192", "\u00B1", "\u221E"}) {
            assertTrue(DictTagger.known(w), "знак «" + w + "» считается незнакомым");
        }
    }

    @Test
    void ошибки_понятны() {
        assertThrows(FormulaException.class, () -> russian("дробь икс"));
        assertThrows(FormulaException.class, () -> russian("делить на два"));
        assertThrows(FormulaException.class, () -> russian("(икс плюс один"));
        assertThrows(FormulaException.class, () -> russian("плюс в квадрате"));
        assertThrows(FormulaException.class, () -> russian("найти"));
    }

    @Test
    void факториал_словом_и_знаком() {
        assertSameFormula("n!", "эн факториал");
        assertSameFormula("(x + 1)!", "(икс плюс один) факториал");
        assertSameFormula("frac{n!}{k!}", "дробь числитель эн факториал знаменатель ка факториал");
        assertSameFormula("n!", "n!"); // знак прямо в русском тексте
        assertHas("эн факториал", "<mi>n</mi><mo>!</mo>");
    }

    @Test
    void производная_штрихом() {
        assertSameFormula("f^{prime} x", "эф штрих от икс");
        assertSameFormula("f^{prime prime}", "эф двойной штрих");
        assertSameFormula("x^{prime prime prime} + 1", "икс тройной штрих плюс один");
        assertSameFormula("(x + y)^{prime}", "производная от (икс плюс игрек)");
        assertSameFormula("f^{prime}(x)", "f'(x)"); // штрих прямо в русском тексте
        assertHas("эф штрих", "<msup><mi>f</mi><mo>\u2032</mo></msup>");
        // штрих после степени относится ко всей степени
        assertSameFormula("(x^{2})^{prime}", "(икс в квадрате) штрих");
    }

    @Test
    void система_уравнений_и_совокупность() {
        assertSameFormula("cases{x + y = 3; x - y = 1}",
                "система уравнений (икс плюс игрек равно три; икс минус игрек равно один)");
        assertSameFormula("bcases{x = 1; y = 2}", "совокупность (икс равно один; игрек равно два)");
        // без скобок система идёт до слова «это», дальше формула продолжается
        assertSameFormula("cases{x = 1; y = 2} + 1", "система икс равно один; игрек равно два, это плюс один");
        // закрывающей скобки нет: в close стоит пробел (пустое значение Word превращает в текст «true»)
        assertHas("система (икс равно один; игрек равно два)", "<mfenced open=\"{\" close=\" \"><mtable>");
    }

    @Test
    void штрих_производной_и_ударение_разные_вещи() {
        // «штрих» после выражения — производная; значок ударения над буквой — «с ударением»
        assertSameFormula("x^{prime}", "икс штрих");
        assertSameFormula("acute{x}", "икс с ударением");
        assertSameFormula("acute{x}", "икс со штрихом"); // так говорили раньше, тоже понимается
    }
}
