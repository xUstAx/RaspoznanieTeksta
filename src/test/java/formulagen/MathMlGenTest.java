package formulagen;

import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Проверки генератора MathML: разбор описания и корректность XML. */
class MathMlGenTest {

    private static String mathMl(String description) {
        return FormulaGenerator.generateMathMl(description);
    }

    /** Сгенерированный MathML обязан быть корректным XML-документом. */
    private static void assertWellFormed(String mathMl) {
        assertDoesNotThrow(() -> DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(mathMl.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void простое_выражение() {
        String mml = mathMl("x + 1");
        assertWellFormed(mml);
        assertTrue(mml.contains("<mi>x</mi>"));
        assertTrue(mml.contains("<mo>+</mo>"));
        assertTrue(mml.contains("<mn>1</mn>"));
    }

    @Test
    void дробь_через_слэш() {
        String mml = mathMl("a/b");
        assertWellFormed(mml);
        assertTrue(mml.contains("<mfrac>"));
    }

    @Test
    void дробь_frac_со_скобкой_в_числителе() {
        String mml = mathMl("frac{x+1}{x-1}");
        assertWellFormed(mml);
        assertTrue(mml.contains("<mfrac>"));
    }

    @Test
    void степень_и_индекс() {
        assertWellFormed(mathMl("x^2"));
        assertTrue(mathMl("x^2").contains("<msup>"));
        assertTrue(mathMl("x_i").contains("<msub>"));
        assertTrue(mathMl("x_1^2").contains("<msubsup>"));
    }

    @Test
    void корни() {
        String sqrt = mathMl("sqrt{x+1}");
        assertWellFormed(sqrt);
        assertTrue(sqrt.contains("<msqrt>"));

        String root = mathMl("root{3}{x}");
        assertWellFormed(root);
        assertTrue(root.contains("<mroot>"));
    }

    @Test
    void интеграл_с_пределами() {
        String mml = mathMl("int_0^1 x^2 dx");
        assertWellFormed(mml);
        assertTrue(mml.contains("<msubsup>"));
        assertTrue(mml.contains("\u222B")); // ∫
    }

    @Test
    void сумма_и_лимит() {
        String sum = mathMl("sum_{i=1}^{n} i");
        assertWellFormed(sum);
        assertTrue(sum.contains("\u2211")); // ∑

        String lim = mathMl("lim_{x to 0} sin(x)/x");
        assertWellFormed(lim);
        assertTrue(lim.contains("<munder>")); // lim с пределом снизу
    }

    @Test
    void греческие_буквы() {
        String mml = mathMl("alpha + beta");
        assertWellFormed(mml);
        assertTrue(mml.contains("\u03B1")); // α
        assertTrue(mml.contains("\u03B2")); // β
    }

    @Test
    void бесконечность_и_стрелка() {
        String mml = mathMl("x to infty");
        assertWellFormed(mml);
        assertTrue(mml.contains("\u2192")); // →
        assertTrue(mml.contains("\u221E")); // ∞
    }

    @Test
    void модуль_и_акценты() {
        assertWellFormed(mathMl("abs{x}"));
        assertWellFormed(mathMl("bar{x}"));
        assertWellFormed(mathMl("vec{v}"));
        assertWellFormed(mathMl("hat{x}"));
    }

    @Test
    void формула_корней_квадратного_уравнения() {
        String mml = mathMl("frac{-b pm sqrt{b^2 - 4ac}}{2a}");
        assertWellFormed(mml);
        assertTrue(mml.contains("<mfrac>"));
        assertTrue(mml.contains("<msqrt>"));
        assertTrue(mml.contains("\u00B1")); // ±
    }

    @Test
    void вложенные_скобки_группируются() {
        assertWellFormed(mathMl("(x+1)*(x-1)"));
        assertWellFormed(mathMl("e^{-x^2}"));
    }

    @Test
    void ошибка_незакрытая_скобка() {
        assertThrows(FormulaException.class, () -> mathMl("sqrt{x"));
    }

    @Test
    void ошибка_лишняя_скобка() {
        assertThrows(FormulaException.class, () -> mathMl("x}"));
    }

    @Test
    void ошибка_висячий_индекс() {
        assertThrows(FormulaException.class, () -> mathMl("^2"));
    }

    @Test
    void линейная_запись() {
        String linear = FormulaGenerator.generateLinear("a/b");
        assertEquals("(a)/(b)", linear);

        String linear2 = FormulaGenerator.generateLinear("x_1^2");
        assertEquals("x_{1}^{2}", linear2);
    }
}
