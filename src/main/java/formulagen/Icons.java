package formulagen;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

// рисованные значки интерфейса: формулы ленты (JLatexMath), шестерёнка, кнопки
// для Word и Mathcad. картинка каждого значка заранее рисуется в двойном размере
// а потом уменьшается — так на экране с увеличением они остаются чёткими.
// Цвета берутся из темы, поэтому после смены пресета значки рисуются заново.
//
// Рисует по-прежнему AWT (Graphics2D), просто результат уходит в JavaFX
final class Icons {

    // запас чёткости: картинка рисуется во столько раз крупнее своего размера
    private static final int SHARP = 2;

    // значок с готовой картинкой; вписан в рамку указанного размера по центру
    static final class Picture {
        private final Image image;
        private final int width;
        private final int height;
        private final double ink;

        private Picture(BufferedImage image, int width, int height) {
            this.image = FormulaImage.toFx(image);
            this.width = width;
            this.height = height;
            long painted = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    if ((image.getRGB(x, y) >>> 24) != 0) painted++;
                }
            }
            this.ink = (double) painted / ((long) image.getWidth() * image.getHeight());
        }

        // тот же рисунок в рамке width×height — все значки ряда встают по одной линии
        Picture box(int width, int height) {
            return new Picture(image, width, height, ink);
        }

        private Picture(Image image, int width, int height, double ink) {
            this.image = image;
            this.width = width;
            this.height = height;
            this.ink = ink;
        }

        // доля закрашенных пикселей: 0 — значок пустой (для проверок без экрана)
        double ink() {
            return ink;
        }

        // сама картинка в двойном размере, до сжатия при показе (нужна для рисунка в записке)
        Image raw() {
            return image;
        }

        // рамка width×height с рисунком по центру. рисунок шире рамки (длинное имя
        // функции в палитре «Ещё») — рамка раздвигается, иначе он налезал на соседей
        StackPane view() {
            ImageView view = new ImageView(image);
            double w = Math.ceil(image.getWidth() / SHARP);
            double h = Math.ceil(image.getHeight() / SHARP);
            view.setFitWidth(w);
            view.setFitHeight(h);
            view.setSmooth(true);
            StackPane box = new StackPane(view);
            box.setPrefSize(Math.max(width, w), Math.max(height, h));
            box.setMinSize(StackPane.USE_PREF_SIZE, StackPane.USE_PREF_SIZE);
            return box;
        }
    }

    // рисует формулу: size — кегль в логических пунктах
    static Picture tex(String latex, float size) {
        var icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_DISPLAY, size * SHARP);
        icon.setForeground(Theme.ink());
        BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        icon.paintIcon(null, g, 0, 0);
        g.dispose();
        return new Picture(image, icon.getIconWidth() / SHARP + 1, icon.getIconHeight() / SHARP + 1);
    }

    // значок по рисовальщику, работает в логических координатах width×height
    static Picture vector(int width, int height, Consumer<Graphics2D> painter) {
        BufferedImage image = new BufferedImage(width * SHARP, height * SHARP, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(SHARP, SHARP);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setStroke(new BasicStroke(1f));
        painter.accept(g);
        g.dispose();
        return new Picture(image, width, height);
    }

    // шестерёнка: зубчатый контур с отверстием посередине
    static Picture gear(int size) {
        return vector(size, size, g -> {
            double cx = size / 2d - 0.5;
            double cy = size / 2d - 0.5;
            double body = size * 0.27;
            double tooth = size * 0.47;
            Path2D path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
            boolean first = true;
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                double[] radii = {body, tooth, tooth, body};
                double[] angles = {-12, -7, 7, 12};
                for (int i = 0; i < 4; i++) {
                    double rad = a + Math.toRadians(angles[i]);
                    double x = cx + radii[i] * Math.cos(rad);
                    double y = cy + radii[i] * Math.sin(rad);
                    if (first) {
                        path.moveTo(x, y);
                        first = false;
                    } else {
                        path.lineTo(x, y);
                    }
                }
            }
            path.closePath();
            path.append(new Ellipse2D.Double(cx - body, cy - body, body * 2, body * 2), false);
            double hole = size * 0.12;
            path.append(new Ellipse2D.Double(cx - hole, cy - hole, hole * 2, hole * 2), false);
            g.setColor(Theme.icon());
            g.fill(path);
        });
    }

    // «Вставить в Word»: планшет буфера обмена с листом и зажимом
    static Picture paste() {
        return vector(28, 28, g -> {
            g.setColor(new Color(0xC9D3E0));
            g.fill(new RoundRectangle2D.Float(3.5f, 3.5f, 19, 23, 3, 3));
            g.setColor(new Color(0x6B7A90));
            g.draw(new RoundRectangle2D.Float(3.5f, 3.5f, 19, 23, 3, 3));
            g.setColor(Theme.sheet());
            g.fill(new Rectangle2D.Float(6.5f, 7.5f, 13, 16));
            g.setColor(new Color(0x9AA5B5));
            g.draw(new Rectangle2D.Float(6.5f, 7.5f, 13, 16));
            lines(g, 9, 11, 7, 4);
            g.setColor(new Color(0x5F6B7A));
            g.fill(new RoundRectangle2D.Float(9.5f, 1.5f, 7, 4, 2, 2));
        });
    }

    // «Открыть в Word»: папка, из которой выглядывает лист
    static Picture openWord() {
        return vector(28, 28, g -> {
            g.setColor(Theme.sheet());
            g.fill(new Rectangle2D.Float(9.5f, 2.5f, 11, 14));
            g.setColor(new Color(0x9AA5B5));
            g.draw(new Rectangle2D.Float(9.5f, 2.5f, 11, 14));
            lines(g, 11.5f, 6, 5, 3);
            Path2D folder = new Path2D.Double();
            folder.moveTo(3.5, 8.5);
            folder.lineTo(10.5, 8.5);
            folder.lineTo(12.5, 10.5);
            folder.lineTo(24.5, 10.5);
            folder.lineTo(24.5, 24.5);
            folder.lineTo(3.5, 24.5);
            folder.closePath();
            g.setColor(new Color(0xF7D08A));
            g.fill(folder);
            g.setColor(new Color(0xB98A3A));
            g.draw(folder);
        });
    }

    // «Копировать как текст»: два листа — исходный и его копия
    static Picture copyText() {
        return vector(28, 28, g -> {
            g.setColor(Theme.sheet());
            g.fill(new Rectangle2D.Float(4.5f, 2.5f, 13, 16));
            g.setColor(new Color(0x8A96A8));
            g.draw(new Rectangle2D.Float(4.5f, 2.5f, 13, 16));
            lines(g, 6.5f, 6, 6, 3);
            g.setColor(Theme.sheet());
            g.fill(new Rectangle2D.Float(10.5f, 9.5f, 13, 16));
            g.setColor(new Color(0x6B7A90));
            g.draw(new Rectangle2D.Float(10.5f, 9.5f, 13, 16));
            lines(g, 12.5f, 13, 6, 3);
        });
    }

    // «Сохранить PNG»: лист с рисунком — горы и солнце, как у файлов картинок
    static Picture picture() {
        return vector(28, 28, g -> sheet(g, 3.5f, 5.5f, 21, 17));
    }

    // «Копировать рисунок»: два листа с рисунком
    static Picture copyPicture() {
        return vector(28, 28, g -> {
            g.translate(6, -3);
            g.scale(0.75, 0.75);
            sheet(g, 0, 0, 22, 18);
            g.scale(1 / 0.75, 1 / 0.75);
            g.translate(-6, 3);
            sheet(g, 7.5f, 9.5f, 17, 14);
        });
    }

    // «Открыть в Mathcad»: лист с осями и графиком
    static Picture mathcad() {
        return vector(28, 28, g -> {
            g.setColor(Theme.sheet());
            g.fill(new Rectangle2D.Float(5.5f, 2.5f, 17, 23));
            g.setColor(new Color(0x8A96A8));
            g.draw(new Rectangle2D.Float(5.5f, 2.5f, 17, 23));
            g.setColor(new Color(0x5F6B7A));
            g.draw(new Line2D.Float(8, 6, 8, 21));
            g.draw(new Line2D.Float(8, 21, 20, 21));
            Path2D curve = new Path2D.Double();
            curve.moveTo(9, 17);
            curve.curveTo(11, 20, 13, 19, 14.5, 13);
            curve.curveTo(16, 7, 18, 7, 19.5, 12);
            g.setColor(Theme.accent());
            g.draw(curve);
        });
    }

    // лист с горами и солнцем
    private static void sheet(Graphics2D g, float x, float y, float width, float height) {
        g.setColor(Theme.sheet());
        g.fill(new Rectangle2D.Float(x, y, width, height));
        g.setColor(new Color(0x6B7A90));
        g.draw(new Rectangle2D.Float(x, y, width, height));
        g.setColor(new Color(0x5F8FD6));
        Path2D mountains = new Path2D.Float();
        mountains.moveTo(x + 2, y + height - 2);
        mountains.lineTo(x + width * 0.4f, y + 5);
        mountains.lineTo(x + width * 0.62f, y + height - 2);
        mountains.lineTo(x + 0.75f * width, y + 9);
        mountains.lineTo(x + width - 2, y + height - 2);
        mountains.closePath();
        g.fill(mountains);
        g.setColor(new Color(0xE0A23A));
        g.fill(new Ellipse2D.Float(x + width - 7.5f, y + 3, 4, 4));
    }

    // «Ещё»: два ряда точек — продолжение набора символов
    static Picture more() {
        return vector(26, 22, g -> {
            g.setColor(Theme.icon());
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 3; col++) {
                    g.fill(new Ellipse2D.Float(5 + col * 6, 6 + row * 6, 2.5f, 2.5f));
                }
            }
        });
    }

    // образец пресета: круг цвета темы (светлый или тёмный) с кольцом и пятном акцентного цвета
    static Picture swatch(Theme.Preset preset, int size) {
        return vector(size, size, g -> {
            double d = size - 3d;
            g.setColor(preset.dark() ? new Color(0x3C3F44) : new Color(0xF4F4F4));
            g.fill(new Ellipse2D.Double(1.5, 1.5, d, d));
            g.setColor(preset.accent());
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(2.5, 2.5, d - 2, d - 2));
            double dot = d * 0.42;
            double at = (size - dot) / 2d;
            g.fill(new Ellipse2D.Double(at, at, dot, dot));
        });
    }

    // стрелка вниз — у кнопки со списком вариантов
    static Picture arrow() {
        return vector(8, 5, g -> {
            g.setColor(Theme.icon());
            Path2D triangle = new Path2D.Double();
            triangle.moveTo(0.5, 0.5);
            triangle.lineTo(7.5, 0.5);
            triangle.lineTo(4, 4.5);
            triangle.closePath();
            g.fill(triangle);
        });
    }

    // строки текста на листе: x, y — левый верхний угол первой строки
    private static void lines(Graphics2D g, float x, float y, float width, int count) {
        g.setColor(new Color(0x8A96A8));
        for (int i = 0; i < count; i++) {
            g.draw(new Line2D.Float(x, y + i * 3, x + width, y + i * 3));
        }
    }

    // мелкий кегль подписей ленты — 11/13 от кегля интерфейса, как и было
    static final double SMALL = Theme.UI_FONT.getSize2D() * 11 / 13d;

    private Icons() {}
}
