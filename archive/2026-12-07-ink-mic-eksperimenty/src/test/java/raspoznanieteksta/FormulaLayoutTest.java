package raspoznanieteksta;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import raspoznanieteksta.ImageProcessor.Box;
import raspoznanieteksta.ImageProcessor.Polyline;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Детерминированный тест 2D-раскладки формул: штрихи-полилинии + распознаватель,
 * который называет глиф по ближайшему эталону. Без нейросети — проверяется
 * ЛОГИКА раскладки (дроби, степени, радикалы, группировка штрихов букв).
 */
class FormulaLayoutTest {
    private static final Ink.Lookup LOOKUP = new Ink.Lookup()
            .ref("1", Ink.one(100, 200, 60))
            .ref("2", Ink.two(200, 200, 60))
            .ref("x", Ink.ex(300, 200, 60))
            .ref("+", Ink.plus(400, 165, 60))
            .ref("=", Ink.equals(500, 165, 60));

    /** Формульный разбор последовательности глифов (путь приложения). */
    private static FormulaLayout.ParseResult formula(Polyline[]... glyphs) {
        List<Polyline> strokes = new java.util.ArrayList<>();
        for (Polyline[] g : glyphs) {
            for (Polyline pl : g) strokes.add(pl);
        }
        return Ink.formula(strokes, LOOKUP);
    }

    @Test
    void fractionOverBar() {
        // числитель «1» над чертой, «2» под чертой
        FormulaLayout.ParseResult p = formula(
                Ink.one(100, 140, 60), Ink.bar(85, 200, 150), Ink.two(150, 215, 60));
        assertEquals("(1)/(2)", p.linear, "дробь 1/2");
        assertTrue(p.structured, "дробь — 2D-структура");
    }

    @Test
    void superscriptRightAboveBase() {
        FormulaLayout.ParseResult p = formula(
                Ink.ex(200, 210, 60), Ink.two(230, 150, 30));
        assertEquals("x^(2)", p.linear, "степень x²");
        assertTrue(p.structured);
    }

    @Test
    void connectedRadicalOverFraction() {
        // случай пользователя: галочка+черта одним штрихом, под чертой дробь 1/x
        FormulaLayout.ParseResult p = formula(
                Ink.radical(100, 94, 140),
                Ink.one(170, 160, 50),
                Ink.bar(130, 210, 173),
                Ink.ex(170, 240, 50));
        assertEquals("√((1)/(x))", p.linear, "радикал над дробью");
        assertTrue(p.structured);
    }

    @Test
    void multiStrokeLettersStayOneGlyph() {
        // «П» и «Н» из трёх штрихов каждый: группируются в 2 глифа,
        // метки-заглушки «#» (раскладка, не распознавание)
        FormulaLayout.FragmentResult hash = new FormulaLayout.FragmentResult("#", "#", "#");
        List<Polyline> strokes = new java.util.ArrayList<>();
        for (Polyline[] g : new Polyline[][]{Ink.letterP(100, 100), Ink.letterH(250, 100)}) {
            for (Polyline pl : g) strokes.add(pl);
        }
        FormulaLayout.ParseResult p = FormulaLayout.parseLine(
                Ink.render(strokes), strokes, Ink.W, Ink.H, true, box -> hash);
        assertEquals("##", p.linear, "две буквы — два глифа");
        assertFalse(p.structured);
        assertEquals(2, p.glyphs.size(), "картинки глифов для окна кандидатов");
    }

    @Test
    void plusEqualsLine() {
        FormulaLayout.ParseResult p = formula(
                Ink.one(60, 180, 60), Ink.plus(150, 150, 60),
                Ink.equals(260, 150, 60), Ink.two(370, 180, 60));
        assertEquals("1+=2", p.linear, "многоштриховые «+» и «=» в строке");
        assertFalse(p.linear.contains("√("));
    }

    @Test
    void horizontalBarsDoNotBecomeRadicals() {
        // «+» и «=» не должны превращаться в радикал при наличии содержимого
        FormulaLayout.ParseResult p = formula(
                Ink.one(60, 180, 60), Ink.plus(150, 150, 60), Ink.two(240, 180, 60));
        assertFalse(p.linear.contains("√("), "«+» не радикал: " + p.linear);
    }
}
