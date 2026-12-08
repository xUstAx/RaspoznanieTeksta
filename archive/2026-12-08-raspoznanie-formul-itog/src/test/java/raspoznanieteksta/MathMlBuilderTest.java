package raspoznanieteksta;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Линейная строка → MathML для редактора уравнений Word. */
class MathMlBuilderTest {

    static String ascii(String s) {
        return s.replace("√", "{SQRT}").replace("π", "{PI}").replace("|", "{BAR}")
                .replace("≤", "{LE}").replace("≥", "{GE}").replace("≠", "{NE}")
                .replace("⋅", "*");
    }

    static String ml(String formula) {
        return ascii(MathMlBuilder.toMathMl(formula));
    }

    @Test
    void sineLine() {
        assertEquals("<math xmlns=\"http://www.w3.org/1998/Math/MathML\"><mi>sin</mi>"
                        + "<mrow><mi>x</mi></mrow><mo>+</mo><mn>2</mn><mo>=</mo><mn>5</mn></math>",
                ml("sin(x)+2=5"));
    }

    @Test
    void fractionWithSuperscript() {
        assertEquals("<math xmlns=\"http://www.w3.org/1998/Math/MathML\"><mfrac>"
                        + "<msup><mi>x</mi><mn>2</mn></msup><mn>3</mn></mfrac></math>",
                ml("x^2/3"));
    }

    @Test
    void dotOperator() {
        assertTrue(ml("a*b+c").contains("<mo>&#8901;</mo>"), "«*» превращается в ⋅ (&#8901;)");
    }

    @Test
    void functionPowerIsWholeName() {
        String m = ml("sin^2(x)");
        assertTrue(m.contains("<msup><mi>sin</mi><mn>2</mn></msup>"),
                "степень относится к имени функции целиком: " + m);
    }

    @Test
    void squareRoot() {
        String m = ml("√(x+1)");
        assertTrue(m.contains("<msqrt><mrow><mi>x</mi><mo>+</mo><mn>1</mn></mrow></msqrt>"),
                "корень из выражения: " + m);
        assertTrue(ml("√9").contains("<msqrt><mn>9</mn></msqrt>"), "корень из числа");
    }

    @Test
    void subscript() {
        assertTrue(ml("x_(1)+a/b").contains("<msub><mi>x</mi><mrow><mn>1</mn></mrow></msub>"),
                "индекс: " + ml("x_(1)+a/b"));
    }

    @Test
    void comparisons() {
        assertTrue(ml("x≤2").contains("<mo>{LE}</mo>"));
        assertTrue(ml("y≥3").contains("<mo>{GE}</mo>"));
        assertTrue(ml("a≠b").contains("<mo>{NE}</mo>"));
        assertTrue(ml("|x|").contains("{BAR}"), "модуль: " + ml("|x|"));
    }

    @Test
    void decimalComma() {
        assertTrue(ml("2,5*y").contains("<mn>2,5</mn>"), "десятичная запятая: " + ml("2,5*y"));
    }
}
