package raspoznanieteksta;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import raspoznanieteksta.ImageProcessor.Polyline;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Медленный интеграционный тест: настоящие движки (нейросеть + kNN) на базе
 * приложения, путь как в UI — штрихи, режим «Формулы». Пропускается, если
 * база data/samples.dat не сгенерирована.
 */
@Tag("slow")
class FormulaIntegrationTest {

    static EnsembleEngine ens;

    /** Соединённый радикал (галочка + черта одним штрихом) над дробью 1/x. */
    private static List<Polyline> radicalOverFraction() {
        List<Polyline> strokes = new ArrayList<>();
        strokes.add(new Polyline(Ink.poly(
                30, 130, 54, 186, 84, 116, 244, 116), 6f));
        strokes.add(new Polyline(Ink.poly(
                120, 152, 126, 158, 126, 200), 6f));
        strokes.add(new Polyline(Ink.poly(
                105, 205, 135, 205), 6f));
        strokes.add(new Polyline(Ink.poly(
                110, 215, 133, 250), 6f));
        strokes.add(new Polyline(Ink.poly(
                133, 215, 110, 250), 6f));
        return strokes;
    }

    @Test
    void radicalOverFractionWithRealEngines() throws Exception {
        var store = SampleData.loadSyntheticBase();
        org.junit.jupiter.api.Assumptions.assumeTrue(store != null,
                "база data/samples.dat не сгенерирована — тест пропущен");
        var nn = new NeuralEngine(store);
        nn.retrain();
        ens = new EnsembleEngine(store, nn);
        Predicate<String> formulas = x -> x.matches("[0-9+\\-*/=().^,<>a-z√π|≤≥≠]");

        List<Polyline> strokes = radicalOverFraction();
        FormulaLayout.ParseResult p = FormulaLayout.parseLine(
                Ink.render(strokes), strokes, Ink.W, Ink.H, true,
                box -> {
                    double[] f = ImageProcessor.extractFeatures(box.image);
                    if (f == null) return new FormulaLayout.FragmentResult("?", "?", "?");
                    var t = ens.recognize(f, 1, formulas);
                    String label = t.isEmpty() ? "?" : t.get(0).getKey();
                    return new FormulaLayout.FragmentResult(label,
                            t.isEmpty() || ens.getLastNnTop().isEmpty()
                                    ? "?" : ens.getLastNnTop().get(0).getKey(),
                            t.isEmpty() || ens.getLastKnnTop().isEmpty()
                                    ? "?" : ens.getLastKnnTop().get(0).getKey());
                });

        assertTrue(p.structured, "радикал над дробью — 2D-структура");
        assertTrue(p.linear.startsWith("√("), "начинается с корня: " + p.linear);
        assertTrue(p.linear.contains("/"), "под корнем дробь: " + p.linear);
        String mathMl = MathMlBuilder.toMathMl(p.linear);
        assertTrue(mathMl.contains("<msqrt>") && mathMl.contains("<mfrac>"),
                "MathML содержит корень и дробь: " + mathMl);
    }
}
