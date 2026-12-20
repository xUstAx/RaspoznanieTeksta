package formulagen;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Проверки панели предпросмотра: формула рисуется, подпись стоит под ней. */
class PreviewPanelTest {

    private Theme.Preset preset;

    /** «Пустые» пиксели здесь считаются белыми — это верно для светлого пресета, а не для выбранного в программе. */
    @BeforeEach
    void светлый_пресет() {
        preset = Theme.current();
        Theme.apply(Theme.DEFAULT, false);
    }

    @AfterEach
    void вернуть_пресет() {
        Theme.apply(preset, false);
    }

    private static PreviewPanel shown(String description) {
        PreviewPanel panel = new PreviewPanel();
        panel.setSize(400, 300);
        Ast.Row formula = Parser.parse(description);
        panel.showFormula(formula, MathMlGen.toLinear(formula));
        return panel;
    }

    /** Рисует панель в память (без экрана). */
    private static BufferedImage paint(PreviewPanel panel) {
        BufferedImage img = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        panel.paint(g);
        g.dispose();
        return img;
    }

    /** Непустые пиксели в строках [from, to). */
    private static long ink(BufferedImage img, int from, int to) {
        long n = 0;
        for (int y = from; y < to; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF) n++;
            }
        }
        return n;
    }

    /** Самый тёмный непустой пиксель в строках [from, to). */
    private static int darkest(BufferedImage img, int from, int to) {
        int min = 255;
        for (int y = from; y < to; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int p = img.getRGB(x, y) & 0xFF;
                if (p != 255) min = Math.min(min, p);
            }
        }
        return min;
    }

    @Test
    void формула_рисуется_а_подпись_стоит_под_ней() {
        PreviewPanel panel = shown("frac{-b pm sqrt{b^2 - 4ac}}{2a}");
        assertEquals("(−b±sqrt(b^{2}−4ac))/(2a)", panel.getCaptionText());
        BufferedImage img = paint(panel);
        int capTop = panel.getHeight() - panel.captionHeight(panel.getWidth());
        assertTrue(capTop > 0 && capTop < panel.getHeight(), "нет полосы подписи");
        assertTrue(ink(img, 0, capTop) > 500, "формула не нарисована");
        assertTrue(ink(img, capTop, panel.getHeight()) > 50, "подпись не нарисована");
    }

    @Test
    void разные_формулы_дают_разные_картинки() {
        long a = ink(paint(shown("x + 1")), 0, 300);
        long b = ink(paint(shown("frac{a}{b}")), 0, 300);
        assertTrue(a > 0 && b > 0 && a != b);
    }

    @Test
    void длинная_формула_и_подпись_влезают_в_панель() {
        PreviewPanel panel = shown("frac{a + b + c + d + e + f + g + h + i + j + k}{x + y + z + u + v + w}");
        int capTop = panel.getHeight() - panel.captionHeight(panel.getWidth());
        assertTrue(ink(paint(panel), 0, capTop) > 500, "формула не нарисована");
        assertTrue(panel.captionHeight(120) > panel.captionHeight(400), "длинная подпись должна переноситься");
    }

    @Test
    void перенос_по_словам() {
        Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
        FontMetrics fm = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
                .createGraphics().getFontMetrics(font);
        int w = fm.stringWidth("aaa bbb");
        assertEquals(List.of("aaa bbb", "ccc"), PreviewPanel.wrap("aaa bbb ccc", fm, w));
        assertEquals(List.of("aaa", "bbb"), PreviewPanel.wrap("aaa bbb", fm, fm.stringWidth("aaa")));
    }

    @Test
    void бледность_и_очистка() {
        PreviewPanel panel = shown("x^2");
        int capTop = panel.getHeight() - panel.captionHeight(panel.getWidth());
        assertTrue(darkest(paint(panel), 0, capTop) < 100, "свежая формула должна быть чёрной");
        panel.markStale();
        assertTrue(darkest(paint(panel), 0, capTop) > 150, "после ошибки разбора формула должна бледнеть");
        panel.clear();
        BufferedImage img = paint(panel);
        assertEquals(0, ink(img, 0, panel.getHeight()));
        assertEquals("", panel.getCaptionText());
    }
}
