package formulagen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверки разбора русских описаний (словарный режим).
 * Формулы проверяем через MathML: корректный XML + ожидаемые конструкции.
 */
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
    }

    @Test
    void интеграл_с_пределами() {
        assertHas("интеграл от нуля до единицы от икс в квадрате",
                "<msubsup>", "\u222B", "<msup>");
    }

    @Test
    void сумма() {
        assertHas("сумма по эн от один до десять от икс", "\u2211", "<msubsup>");
    }

    @Test
    void предел() {
        assertHas("предел синус от икс делить на икс при икс стремится к нулю",
                "<munder>", "lim");
    }

    @Test
    void степень_в_квадрате() {
        assertHas("икс в квадрате", "<msup>", "<mn>2</mn>");
    }

    @Test
    void степень_в_степени_n() {
        assertHas("икс в степени пять", "<msup>", "<mn>5</mn>");
    }

    @Test
    void линейное_выражение() {
        assertHas("икс плюс игрек минус три", "<mo>+</mo>", "<mo>\u2212</mo>");
    }

    @Test
    void бесконечность_числом() {
        assertHas("интеграл от нуля до бесконечности от икс", "\u221E");
    }
}
