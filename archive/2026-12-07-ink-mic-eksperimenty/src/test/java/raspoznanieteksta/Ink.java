package raspoznanieteksta;

import raspoznanieteksta.ImageProcessor.Polyline;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Вспомогательный код тестов: «рукописные» штрихи полилиниями, рендер штрихов
 * в растр (так же, как это делает DrawPanel) и распознаватель-справочник,
 * который называет глиф по ближайшему эталонному начертанию.
 */
final class Ink {
    static final int W = 600;
    static final int H = 300;
    static final float PEN = 6f;

    private Ink() {}

    static List<Point> poly(int... xy) {
        List<Point> pts = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) pts.add(new Point(xy[i], xy[i + 1]));
        return pts;
    }

    static List<Point> line(int x1, int y1, int x2, int y2) {
        return poly(x1, y1, x2, y2);
    }

    /** Точки дуги эллипса от угла a0 к a1 (градусы; на экране 90° — низ, 270° — верх). */
    static List<Point> arc(int cx, int cy, int rx, int ry, double a0, double a1) {
        List<Point> pts = new ArrayList<>();
        int n = Math.max(8, (int) Math.abs(a1 - a0) / 6);
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(a0 + (a1 - a0) * i / n);
            pts.add(new Point((int) Math.round(cx + rx * Math.cos(a)),
                    (int) Math.round(cy + ry * Math.sin(a))));
        }
        return pts;
    }

    @SafeVarargs
    static List<Point> join(List<Point>... parts) {
        List<Point> pts = new ArrayList<>();
        for (List<Point> p : parts) pts.addAll(p);
        return pts;
    }

    static Polyline stroke(List<Point> pts) {
        return new Polyline(pts, PEN);
    }

    @SafeVarargs
    static List<Polyline> glyphs(Polyline[]... glyphs) {
        List<Polyline> out = new ArrayList<>();
        for (Polyline[] g : glyphs) out.addAll(java.util.Arrays.asList(g));
        return out;
    }

    // ============ «рукописные» начертания ============
    // (x, base) — точка внизу глифа по базовой линии, h — высота

    /** «1»: флажок и стойка одним штрихом. */
    static Polyline[] one(int x, int base, int h) {
        return new Polyline[]{stroke(poly(x - h / 5, base - h * 7 / 10, x, base - h * 4 / 5, x, base))};
    }

    /** «2»: верхняя дуга, наклонная и основание одним штрихом. */
    static Polyline[] two(int x, int base, int h) {
        int r = h * 3 / 10;
        return new Polyline[]{stroke(join(
                arc(x, base - h + r, r, r, 180, 360),
                poly(x + r, base - h + r, x - r, base),
                poly(x - r, base, x + r, base)))};
    }

    /** «x» двумя диагоналями. */
    static Polyline[] ex(int x, int base, int h) {
        int w = h * 9 / 10;
        return new Polyline[]{
                stroke(poly(x - w / 2, base - h, x + w / 2, base)),
                stroke(poly(x + w / 2, base - h, x - w / 2, base))};
    }

    /** «+» двумя штрихами; (cx, cy) — центр. */
    static Polyline[] plus(int cx, int cy, int size) {
        return new Polyline[]{
                stroke(poly(cx - size / 2, cy, cx + size / 2, cy)),
                stroke(poly(cx, cy - size / 2, cx, cy + size / 2))};
    }

    /** «=» двумя штрихами; (cx, cy) — центр. */
    static Polyline[] equals(int cx, int cy, int size) {
        return new Polyline[]{
                stroke(poly(cx - size / 2, cy - size / 6, cx + size / 2, cy - size / 6)),
                stroke(poly(cx - size / 2, cy + size / 6, cx + size / 2, cy + size / 6))};
    }

    /** «П»: перекладина и две стойки (три штриха). */
    static Polyline[] letterP(int x, int top) {
        return new Polyline[]{
                stroke(poly(x, top, x + 80, top)),
                stroke(poly(x, top, x, top + 70)),
                stroke(poly(x + 80, top, x + 80, top + 70))};
    }

    /** «Н»: две стойки и средняя перекладина (три штриха). */
    static Polyline[] letterH(int x, int top) {
        return new Polyline[]{
                stroke(poly(x, top, x, top + 70)),
                stroke(poly(x + 60, top, x + 60, top + 70)),
                stroke(poly(x, top + 35, x + 60, top + 35))};
    }

    /** «π»: перекладина и две стойки (три штриха). */
    static Polyline[] pi(int x, int top) {
        return new Polyline[]{
                stroke(poly(x, top, x + 70, top)),
                stroke(poly(x + 15, top, x + 15, top + 60)),
                stroke(poly(x + 55, top, x + 55, top + 60))};
    }

    /** «i»: стойка и точка-клик над ней. */
    static Polyline[] letterI(int x, int top) {
        return new Polyline[]{stroke(poly(x, top + 12, x, top + 70)), stroke(poly(x, top))};
    }

    /** «j»: стойка и точка-клик под ней. */
    static Polyline[] letterJ(int x, int top) {
        return new Polyline[]{stroke(poly(x, top, x, top + 58)), stroke(poly(x, top + 70))};
    }

    /** Дробная черта. */
    static Polyline[] bar(int x1, int x2, int y) {
        return new Polyline[]{stroke(poly(x1, y, x2, y))};
    }

    /** Галочка радикала БЕЗ черты; (x, top) — вершина длинного штриха. */
    static Polyline[] check(int x, int top) {
        return new Polyline[]{stroke(poly(x, top + 20, x + 18, top + 76, x + 54, top))};
    }

    /** Соединённый радикал: галочка и черта одним штрихом; (x, top) — вершина. */
    static Polyline[] radical(int x, int top, int barLen) {
        return new Polyline[]{stroke(poly(x, top + 20, x + 18, top + 76, x + 54, top,
                x + 54 + barLen, top))};
    }

    /** Точка-клик. */
    static Polyline[] dot(int x, int y) {
        return new Polyline[]{stroke(poly(x, y))};
    }

    // ============ рендер и разбор ============

    /** Растер штрихов — тот же рендер, что и DrawPanel.getImage(). */
    static BufferedImage render(List<Polyline> strokes) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.BLACK);
        for (Polyline s : strokes) {
            g.setStroke(new BasicStroke(s.width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            List<Point> pts = s.points;
            if (pts.size() == 1) {
                Point p = pts.get(0);
                g.fillOval(p.x - (int) s.width / 2, p.y - (int) s.width / 2,
                        (int) s.width, (int) s.width);
                continue;
            }
            for (int i = 1; i < pts.size(); i++) {
                Point a = pts.get(i - 1), b = pts.get(i);
                g.draw(new Line2D.Double(a.x, a.y, b.x, b.y));
            }
        }
        g.dispose();
        return img;
    }

    /** Разбор в режиме «Формулы» — путь приложения: штрихи + 2D-структура. */
    static FormulaLayout.ParseResult formula(List<Polyline> strokes,
                                              Function<ImageProcessor.Box, FormulaLayout.FragmentResult> rec) {
        return FormulaLayout.parseLine(render(strokes), strokes, W, H, true, rec);
    }

    /** Разбор в текстовом режиме — путь приложения: колонковая сегментация растра. */
    static FormulaLayout.ParseResult text(List<Polyline> strokes,
                                          Function<ImageProcessor.Box, FormulaLayout.FragmentResult> rec) {
        return FormulaLayout.parseLine(render(strokes), strokes, W, H, false, rec);
    }

    static double[] features(BufferedImage img) {
        return FeatureOps.smoothAndCenter(ImageProcessor.extractFeatures(img));
    }

    static double distance(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            double d = a[i] - b[i];
            s += d * d;
        }
        return Math.sqrt(s);
    }

    /**
     * Распознаватель-справочник: называет глиф по ближайшему эталонному
     * начертанию. Даёт детерминированные тесты раскладки без нейросети.
     */
    static final class Lookup implements Function<ImageProcessor.Box, FormulaLayout.FragmentResult> {
        private final List<String> labels = new ArrayList<>();
        private final List<double[]> feats = new ArrayList<>();

        /** Добавляет эталон: начертание прогоняется через тот же конвейер, что и строка. */
        Lookup ref(String label, Polyline[] glyph) {
            List<BufferedImage> captured = new ArrayList<>();
            FormulaLayout.parseLine(render(java.util.Arrays.asList(glyph)),
                    java.util.Arrays.asList(glyph), W, H, true, box -> {
                        captured.add(box.image);
                        return new FormulaLayout.FragmentResult("?", "?", "?");
                    });
            if (captured.size() != 1) {
                throw new IllegalStateException("Эталон «" + label + "» должен разбираться "
                        + "в один глиф, получилось " + captured.size());
            }
            labels.add(label);
            feats.add(features(captured.get(0)));
            return this;
        }

        @Override
        public FormulaLayout.FragmentResult apply(ImageProcessor.Box box) {
            double[] q = features(box.image);
            int best = 0;
            double bestD = Double.MAX_VALUE;
            for (int i = 0; i < feats.size(); i++) {
                double d = distance(q, feats.get(i));
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            String l = labels.get(best);
            return new FormulaLayout.FragmentResult(l, l, l);
        }
    }
}
