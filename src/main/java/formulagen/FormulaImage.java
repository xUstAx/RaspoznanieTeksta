package formulagen;

import javafx.scene.image.Image;
import javafx.scene.image.PixelBuffer;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.IntBuffer;

// рисует формулу картинкой через JLatexMath. этим пользуется предпросмотр слева,
// значки ленты (через Icons) и сохранение в PNG для Mathcad
final class FormulaImage {

    // запас чёткости: для экрана картинка рисуется во столько раз крупнее и уменьшается при показе
    static final int SHARP = 2;

    // формула → картинка: size — кегль, ink — цвет формулы, фон прозрачный.
    // Бросает RuntimeException если LaTeX кривой
    static BufferedImage render(String latex, float size, Color ink) {
        var icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_DISPLAY, size);
        icon.setForeground(ink);
        BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(), BufferedImage.TYPE_INT_ARGB);
        paint(icon, image, 0, 0);
        return image;
    }

    // формула чёрным по белому с полями pad вокруг — так её сохраняют в PNG и несут в Mathcad
    static BufferedImage onPaper(String latex, float size, int pad) {
        var icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_DISPLAY, size);
        icon.setForeground(Color.BLACK);
        int width = icon.getIconWidth() + 2 * pad;
        int height = icon.getIconHeight() + 2 * pad;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        icon.paintIcon(null, g, pad, pad);
        g.dispose();
        return image;
    }

    private static void paint(TeXIcon icon, BufferedImage image, int x, int y) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        icon.paintIcon(null, g, x, y);
        g.dispose();
    }

    // та же картинка для показа на экране (с запасом чёткости SHARP)
    static Image screen(String latex, float size, Color ink) {
        return toFx(render(latex, size * SHARP, ink));
    }

    // AWT-картинку — в картинку JavaFX. штатный мост SwingFXUtils лежит в отдельном модуле
    // javafx-swing, ради десятка строк тащить его не будем: копируем пиксели сами, альфу
    // умножаем на цвет — JavaFX ждёт premultiplied
    static Image toFx(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int a = p >>> 24;
            if (a == 255) continue;
            int r = ((p >> 16) & 0xFF) * a / 255;
            int g = ((p >> 8) & 0xFF) * a / 255;
            int b = (p & 0xFF) * a / 255;
            pixels[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        PixelBuffer<IntBuffer> buffer = new PixelBuffer<>(width, height, IntBuffer.wrap(pixels),
                PixelFormat.getIntArgbPreInstance());
        return new WritableImage(buffer);
    }

    private FormulaImage() {}
}
