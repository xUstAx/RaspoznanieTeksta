package raspoznanieteksta;

import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Штриховая сегментация + группировка штрихов буквы: «П», «Н», «π» из трёх
 * штрихов — один глиф; соседние буквы не сливаются; точка-клик — символ.
 * Группировка выполняется в FormulaLayout.parseBoxes (после поиска черт).
 */
class StrokeSegmentationTest {

    static ImageProcessor.Polyline stroke(int... xy) {
        List<Point> pts = new java.util.ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) pts.add(new Point(xy[i], xy[i + 1]));
        return new ImageProcessor.Polyline(pts, 6f);
    }

    static FormulaLayout.ParseResult parse(ImageProcessor.Polyline... strokes) {
        return FormulaLayout.parseBoxes(
                ImageProcessor.segmentStrokeInk(java.util.Arrays.asList(strokes), 600, 300),
                img -> new FormulaLayout.FragmentResult("#", "#", "#"));
    }

    @Test
    void letterPThreeStrokesOneGlyph() {
        FormulaLayout.ParseResult p = parse(
                stroke(60, 100, 140, 100),
                stroke(60, 100, 60, 170),
                stroke(140, 100, 140, 170));
        assertEquals("#", p.linear, "«П» из трёх штрихов — один глиф");
        assertEquals(1, p.glyphs.size());
    }

    @Test
    void letterHThreeStrokesOneGlyph() {
        FormulaLayout.ParseResult p = parse(
                stroke(60, 100, 60, 170),
                stroke(120, 100, 120, 170),
                stroke(60, 135, 120, 135));
        assertEquals("#", p.linear, "«H» из трёх штрихов — один глиф");
        assertEquals(1, p.glyphs.size());
    }

    @Test
    void piThreeStrokesOneGlyph() {
        FormulaLayout.ParseResult p = parse(
                stroke(60, 110, 130, 110),
                stroke(75, 110, 75, 170),
                stroke(115, 110, 115, 170));
        assertEquals("#", p.linear, "«π» из трёх штрихов — один глиф");
    }

    @Test
    void twoLettersStaySeparate() {
        FormulaLayout.ParseResult p = parse(
                stroke(60, 100, 140, 100),
                stroke(60, 100, 60, 170),
                stroke(140, 100, 140, 170),
                stroke(260, 100, 340, 100),
                stroke(260, 100, 260, 170),
                stroke(340, 100, 340, 170));
        assertEquals("##", p.linear, "две «П» рядом — два глифа");
        assertEquals(2, p.glyphs.size());
    }

    @Test
    void dotClickSurvives() {
        FormulaLayout.ParseResult p = parse(stroke(200, 150));
        assertEquals("#", p.linear, "точка-клик — символ, не мусор");
        assertEquals(1, p.glyphs.size());
    }

    @Test
    void dotBelowStrokeMergesAsJ() {
        // «j»: стойка и точка-клик ПОД ней (касп пера касается точки)
        FormulaLayout.ParseResult p = parse(
                stroke(200, 100, 200, 165),
                stroke(200, 172));
        assertEquals("#", p.linear, "«j» — стойка и точка под ней: один глиф");
        assertEquals(1, p.glyphs.size());
    }

    @Test
    void xCrossMerges() {
        FormulaLayout.ParseResult p = parse(
                stroke(200, 110, 260, 180),
                stroke(260, 110, 200, 180));
        assertEquals("#", p.linear, "две диагонали крестом — один глиф «x»");
        assertEquals(1, p.glyphs.size());
    }
}
