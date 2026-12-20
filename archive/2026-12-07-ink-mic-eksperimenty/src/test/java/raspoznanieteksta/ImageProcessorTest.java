package raspoznanieteksta;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Колонковая сегментация строк и извлечение признаков. */
class ImageProcessorTest {

    static void drawLine(BufferedImage img, int x1, int y1, int x2, int y2) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.BLACK);
        g.setStroke(new java.awt.BasicStroke(6f, java.awt.BasicStroke.CAP_ROUND,
                java.awt.BasicStroke.JOIN_ROUND));
        g.drawLine(x1, y1, x2, y2);
        g.dispose();
    }

    static BufferedImage glyph(String ch, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setFont(new Font("Arial", Font.BOLD, 120));
        g.setColor(Color.BLACK);
        g.drawString(ch, 20, h - 40 - 0);
        g.dispose();
        return img;
    }

    @Test
    void emptyCanvasGivesNullFeatures() {
        assertNull(ImageProcessor.extractFeatures(
                new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB)));
    }

    @Test
    void featuresAre400InUnitRange() {
        double[] f = ImageProcessor.extractFeatures(glyph("A", 300, 300));
        assertNotNull(f);
        assertEquals(400, f.length);
        boolean hasInk = false;
        for (double v : f) {
            assertTrue(v >= 0 && v <= 1, "значения в [0,1]");
            if (v > 0.5) hasInk = true;
        }
        assertTrue(hasInk, "есть чернила");
    }

    @Test
    void featuresDeterministic() {
        double[] a = ImageProcessor.extractFeatures(glyph("A", 300, 300));
        double[] b = ImageProcessor.extractFeatures(glyph("A", 300, 300));
        double maxDiff = 0;
        for (int i = 0; i < 400; i++) maxDiff = Math.max(maxDiff, Math.abs(a[i] - b[i]));
        assertEquals(0, maxDiff, 0.01, "одинаковый ввод — одинаковые признаки");
    }

    @Test
    void segmentSpaces() {
        BufferedImage img = new BufferedImage(480, 220, BufferedImage.TYPE_INT_ARGB);
        drawLine(img, 40, 100, 90, 100);
        drawLine(img, 180, 100, 230, 100);
        drawLine(img, 330, 100, 380, 100);
        assertEquals(3, ImageProcessor.segmentSymbols(img, 6).size(),
                "три штриха с пробелами — три символа");
    }

    @Test
    void segmentEmpty() {
        assertEquals(0, ImageProcessor.segmentSymbols(
                new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB), 6).size());
    }

    @Test
    void cropToContentTrimsMargins() {
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        drawLine(img, 60, 80, 140, 120);
        BufferedImage cropped = ImageProcessor.cropToContent(img);
        assertNotNull(cropped);
        assertTrue(cropped.getWidth() < img.getWidth() && cropped.getHeight() < img.getHeight(),
                "обрезка убирает поля");
    }
}
