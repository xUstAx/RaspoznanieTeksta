package raspoznanieteksta;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class ImageProcessor {

    /** Полилиния штриха для штриховой сегментации. */
    public static final class Polyline {
        public final List<Point> points;
        public final float width;

        public Polyline(List<Point> points, float width) {
            this.points = points;
            this.width = width;
        }
    }

    /**
     * Сегментация по ШТРИХАМ (как в Word Ink to Math): каждый штрих —
     * отдельный объект, даже если штрихи соприкасаются на растре.
     * Это решает главную проблему касаний: «1», черта дроби и «x»,
     * нарисованные вплотную, остаются раздельными боксами.
     * Склейка многоштриховых «=»/«+» и диакритика применяются на штрихах.
     *
     * Штрихи одной буквы (например «П» или «π»), нарисованные с отрывом пера,
     * здесь НЕ склеиваются: это делает FormulaLayout, потому что сначала
     * нужно найти черты дробей и радикалов, а мелкие штрихи над буквой —
     * степени, а не части глифа.
     */
    public static List<Box> segmentStrokeInk(List<Polyline> strokes, int w, int h) {
        List<int[]> boxes = new ArrayList<>();
        // рамка каждого штриха в том же порядке, что и сам штрих
        List<int[]> own = new ArrayList<>();
        for (Polyline pl : strokes) {
            if (pl.points.isEmpty()) continue;
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
            for (Point p : pl.points) {
                if (p.x < minX) minX = p.x;
                if (p.x > maxX) maxX = p.x;
                if (p.y < minY) minY = p.y;
                if (p.y > maxY) maxY = p.y;
            }
            // рамка — по чернилам, а не по точкам пера: прямой штрих имеет
            // ширину толщины пера, а не 1 px (иначе правила «+»/«=» его пропускают).
            // Точка-клик (рамка 1×1) — тоже символ (точка над i, «.»)
            int hw = Math.max(1, (int) Math.round(pl.width / 2.0));
            int[] r = {minX - hw, maxX + hw, minY - hw, maxY + hw, 0};
            boxes.add(r);
            own.add(r);
        }
        boxes.sort(Comparator.comparingInt(b -> b[0]));
        mergeMultiStroke(boxes);
        mergeDiacritics(boxes);

        List<Box> result = new ArrayList<>();
        for (int[] b : boxes) {
            int px = Math.max(0, b[0] - 2), py = Math.max(0, b[2] - 2);
            int qx = Math.min(w - 1, b[1] + 2), qy = Math.min(h - 1, b[3] + 2);
            BufferedImage crop = new BufferedImage(qx - px + 1, qy - py + 1,
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = crop.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.BLACK);
            for (int s = 0; s < strokes.size(); s++) {
                Polyline pl = strokes.get(s);
                if (pl.points.isEmpty()) continue;
                // штрих принадлежит НАИМЕНЬШЕМУ боксу, содержащему его целиком:
                // так каждый штрих попадает ровно в один бокс
                if (!contains(b, own.get(s))) continue;
                boolean smaller = false;
                for (int[] o : boxes) {
                    if (o != b && contains(o, own.get(s)) && area(o) < area(b)) {
                        smaller = true;
                        break;
                    }
                }
                if (smaller) continue;
                g.setStroke(new BasicStroke(pl.width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                List<Point> pts = pl.points;
                if (pts.size() == 1) {
                    g.fillOval(pts.get(0).x - px - (int) pl.width / 2,
                            pts.get(0).y - py - (int) pl.width / 2,
                            (int) pl.width, (int) pl.width);
                    continue;
                }
                for (int k = 1; k < pts.size(); k++) {
                    Point a = pts.get(k - 1), d = pts.get(k);
                    g.drawLine(a.x - px, a.y - py, d.x - px, d.y - py);
                }
            }
            g.dispose();
            result.add(new Box(b[0], b[2], b[1], b[3], crop, px, py));
        }
        return result;
    }

    /** Целиком ли бокс outer содержит рамку inner. */
    private static boolean contains(int[] outer, int[] inner) {
        return inner[0] >= outer[0] && inner[1] <= outer[1]
                && inner[2] >= outer[2] && inner[3] <= outer[3];
    }

    private static long area(int[] b) {
        return (long) (b[1] - b[0] + 1) * (b[3] - b[2] + 1);
    }

    public static final int FEATURE_SIZE = 20;

    public static BufferedImage cropToContent(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = src.getRGB(x, y);
                int alpha = (rgb >>> 24) & 0xff;
                if (alpha > 10) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }

        if (maxX < 0) return null;

        int pad = 4;
        minX = Math.max(0, minX - pad);
        minY = Math.max(0, minY - pad);
        maxX = Math.min(w - 1, maxX + pad);
        maxY = Math.min(h - 1, maxY + pad);

        return src.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    public static BufferedImage resizeTo(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(src.getScaledInstance(size, size, Image.SCALE_SMOOTH), 0, 0, null);
        g.dispose();
        return out;
    }

    public static double[] extractFeatures(BufferedImage src) {
        BufferedImage cropped = cropToContent(src);
        if (cropped == null) return null;

        BufferedImage normalized = resizeTo(cropped, FEATURE_SIZE);
        double[] features = new double[FEATURE_SIZE * FEATURE_SIZE];

        for (int y = 0; y < FEATURE_SIZE; y++) {
            for (int x = 0; x < FEATURE_SIZE; x++) {
                int rgb = normalized.getRGB(x, y);
                int alpha = (rgb >>> 24) & 0xff;
                features[y * FEATURE_SIZE + x] = alpha / 255.0;
            }
        }
        return features;
    }

    /**
     * Разбивает изображение на отдельные символы по вертикальным "пустым" столбцам.
     *
     * @param src       изображение холста
     * @param gapPixels сколько пустых столбцов подряд считать границей между символами
     * @return список вырезанных символов слева направо
     */
    public static List<BufferedImage> segmentSymbols(BufferedImage src, int gapPixels) {
        int w = src.getWidth();
        int h = src.getHeight();

        int[] columnFill = new int[w];
        for (int x = 0; x < w; x++) {
            int count = 0;
            for (int y = 0; y < h; y++) {
                int alpha = (src.getRGB(x, y) >>> 24) & 0xff;
                if (alpha > 10) count++;
            }
            columnFill[x] = count;
        }

        List<int[]> ranges = new ArrayList<>();
        int start = -1;
        int emptyRun = 0;

        for (int x = 0; x < w; x++) {
            boolean isEmpty = columnFill[x] == 0;

            if (!isEmpty) {
                if (start == -1) start = x;
                emptyRun = 0;
            } else {
                if (start != -1) {
                    emptyRun++;
                    if (emptyRun >= gapPixels) {
                        ranges.add(new int[]{start, x - emptyRun});
                        start = -1;
                        emptyRun = 0;
                    }
                }
            }
        }
        if (start != -1) {
            int end = w - 1;
            while (end > start && columnFill[end] == 0) end--;
            ranges.add(new int[]{start, end});
        }

        // контент-боксы фрагментов: {x1, x2, y1, y2, mergedFlag}
        List<int[]> boxes = new ArrayList<>();
        for (int[] r : ranges) {
            int x1 = r[0], x2 = r[1];
            if (x2 - x1 + 1 < 2) continue;
            int y1 = -1, y2 = -1;
            for (int x = x1; x <= x2; x++) {
                for (int y = 0; y < h; y++) {
                    if (((src.getRGB(x, y) >>> 24) & 0xff) > 10) {
                        if (y1 < 0 || y < y1) y1 = y;
                        if (y2 < 0 || y > y2) y2 = y;
                    }
                }
            }
            if (y1 < 0) continue;
            boxes.add(new int[]{x1, x2, y1, y2, 0});
        }

        // многоштриховые символы рисуются с отрывом пера (=, +) — склеиваем
        mergeMultiStroke(boxes);

        List<BufferedImage> result = new ArrayList<>();
        for (int[] b : boxes) {
            int x1 = b[0], x2 = b[1], y1 = b[2], y2 = b[3];
            int bw = x2 - x1 + 1, bh = y2 - y1 + 1;
            // склеенные боксы не режем; обычные широкие — как раньше
            if (b[4] == 0 && bh > 0 && (double) bw / bh > 1.7 && bw > 10) {
                splitWide(src, columnFill, x1, x2, h, result);
            } else {
                int px = Math.max(0, x1 - 2), py = Math.max(0, y1 - 2);
                int qx = Math.min(w - 1, x2 + 2), qy = Math.min(h - 1, y2 + 2);
                result.add(src.getSubimage(px, py, qx - px + 1, qy - py + 1));
            }
        }
        return result;
    }

    /** Фрагмент строки: границы контента + вырезанная картинка. */
    public static final class Box {
        public final int x1, y1, x2, y2;
        public final BufferedImage image;
        /** Положение левого верхнего угла картинки на холсте. */
        public final int imgX, imgY;
        public boolean used;

        Box(int x1, int y1, int x2, int y2, BufferedImage image) {
            this(x1, y1, x2, y2, image, x1 - 2, y1 - 2);
        }

        Box(int x1, int y1, int x2, int y2, BufferedImage image, int imgX, int imgY) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2;
            this.image = image;
            this.imgX = imgX;
            this.imgY = imgY;
        }

        public int width() { return x2 - x1 + 1; }
        public int height() { return y2 - y1 + 1; }
        public double aspect() { return height() > 0 ? width() / (double) height() : 0; }
        /** Горизонтальное перекрытие двух боксов (в пикселях). */
        public int overlapX(Box o) {
            return Math.min(x2, o.x2) - Math.max(x1, o.x1) + 1;
        }

        /**
         * Склейка двух боксов в один глиф (штрихи одной буквы, нарисованные
         * с отрывом пера): общая рамка и составная картинка в координатах холста.
         */
        public Box union(Box o) {
            int nx1 = Math.min(x1, o.x1), ny1 = Math.min(y1, o.y1);
            int nx2 = Math.max(x2, o.x2), ny2 = Math.max(y2, o.y2);
            BufferedImage img = new BufferedImage(nx2 - nx1 + 5, ny2 - ny1 + 5,
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.drawImage(image, imgX - (nx1 - 2), imgY - (ny1 - 2), null);
            g.drawImage(o.image, o.imgX - (nx1 - 2), o.imgY - (ny1 - 2), null);
            g.dispose();
            return new Box(nx1, ny1, nx2, ny2, img, nx1 - 2, ny1 - 2);
        }
    }

    /**
     * Приклейка диакритики: крошечный бокс размером с толщину пера (точка над
     * «i», точка под «j») вплотную над крупным боксом по центру либо под узкой
     * стойкой — часть того же символа.
     */
    private static void mergeDiacritics(List<int[]> boxes) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < boxes.size(); i++) {
                int[] small = boxes.get(i);
                int ws = small[1] - small[0] + 1, hs = small[3] - small[2] + 1;
                for (int j = 0; j < boxes.size(); j++) {
                    if (i == j) continue;
                    int[] tall = boxes.get(j);
                    int wt = tall[1] - tall[0] + 1, ht = tall[3] - tall[2] + 1;
                    if (ht <= 0) continue;
                    // диакритика — крошечный бокс: абсолютный + относительный лимит
                    if (ws > 16 || hs > 16 || hs > 0.4 * ht) continue;
                    // мелкий целиком НАД крупным, вплотную (зазор до 35% высоты)
                    boolean above = small[3] <= tall[2] && (tall[2] - small[3]) <= 0.35 * ht;
                    // мелкий целиком ПОД крупным — только если крупный это узкая стойка
                    // ( иначе точка в конце строки приклеится к соседней букве)
                    boolean below = small[2] >= tall[3] && (small[2] - tall[3]) <= 0.35 * ht
                            && wt <= 0.35 * ht;
                    if (!above && !below) continue;
                    // центр мелкого — рядом с крупным (штрих «i» узкий и наклонный)
                    int center = (small[0] + small[1]) / 2;
                    if (center < tall[0] - 0.5 * ht || center > tall[1] + 0.5 * ht) continue;
                    mergeTwo(boxes, i, j);
                    changed = true;
                    break;
                }
                if (changed) break;
            }
        }
    }

    /**
     * Склейка многоштриховых символов, нарисованных с отрывом пера:
     * 1) «=»: две плоские полосы друг над другом;
     * 2) «+»: вертикальный штрих, пронизывающий горизонтальную полосу.
     */
    public static boolean DEBUG_MERGE = false;

    private static void mergeMultiStroke(List<int[]> boxes) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < boxes.size() - 1; i++) {
                int[] a = boxes.get(i), b = boxes.get(i + 1);
                int wa = a[1] - a[0] + 1, ha = a[3] - a[2] + 1;
                int wb = b[1] - b[0] + 1, hb = b[3] - b[2] + 1;
                int ovX = Math.min(a[1], b[1]) - Math.max(a[0], b[0]) + 1;
                int ovY = Math.min(a[3], b[3]) - Math.max(a[2], b[2]) + 1;
                if (wa < 3 || wb < 3 || ovX <= 0) continue;

                // 1) «=»: обе полосы плоские И ТОНКИЕ, одна над другой.
                // Высокая компонента с широкой чертой сверху — соединённый
                // радикал: его черту с дробной склеивать нельзя.
                if (ha <= 14 && hb <= 14
                        && (double) wa / ha >= 1.3 && (double) wb / hb >= 1.3
                        && ovY <= 0.35 * Math.min(ha, hb)) {
                    int vGap = Math.max(a[2], b[2]) - Math.min(a[3], b[3]);
                    int nw = Math.max(a[1], b[1]) - Math.min(a[0], b[0]) + 1;
                    int nh = Math.max(a[3], b[3]) - Math.min(a[2], b[2]) + 1;
                    // зазор считаем от МЕНЬШЕЙ полосы: иначе высокое «нечто»
                    // (радикал) склеивается с дробной чертой под ним
                    if (vGap <= 2.5 * Math.min(ha, hb) && (double) nw / nh <= 3.0) {
                        if (DEBUG_MERGE) System.err.println("rule1= merge " + a[0] + ".." + a[1]
                                + "/" + a[2] + ".." + a[3] + " + " + b[0] + ".." + b[1]
                                + "/" + b[2] + ".." + b[3]);
                        mergeAt(boxes, i);
                        changed = true;
                        break;
                    }
                }

                // 2) «+»: плоская полоса + узкий вертикальный штрих сквозь неё.
                // Только для ТОНКИХ полос: высокая компонента с широкой чертой
                // в верхних строках — это соединённый радикал, и его числитель
                // склеивать нельзя.
                boolean aFlat = (double) wa / ha >= 1.8 && ha <= 14;
                boolean bFlat = (double) wb / hb >= 1.8 && hb <= 14;
                boolean aVert = (double) wa / ha <= 0.8;
                boolean bVert = (double) wb / hb <= 0.8;
                if ((aFlat && bVert) || (bFlat && aVert)) {
                    int[] flat = aFlat ? a : b;
                    int[] vert = aFlat ? b : a;
                    int hf = flat[3] - flat[2] + 1;
                    int hv = vert[3] - vert[2] + 1;
                    int wv = vert[1] - vert[0] + 1;
                    boolean aligned = ovX >= 0.6 * Math.min(wa, wb);
                    boolean narrow = wv <= 0.3 * (flat[1] - flat[0] + 1);
                    // сквозное пересечение: вертикальный штрих торчит С ОБЕИХ
                    // сторон полосы заметно (иначе это числитель, стоящий на черте,
                    // или стойка, примыкающая к перекладине)
                    boolean crossing = ovY > 0 && hv >= 1.2 * hf
                            && vert[2] < flat[2] - 0.5 * hf && vert[3] > flat[3] + 0.5 * hf;
                    if (aligned && narrow && crossing) {
                        if (DEBUG_MERGE) System.err.println("rule2+ merge " + a[0] + ".." + a[1]
                                + "/" + a[2] + ".." + a[3] + " + " + b[0] + ".." + b[1]
                                + "/" + b[2] + ".." + b[3]);
                        mergeAt(boxes, i);
                        changed = true;
                        break;
                    }
                }

                // 3) «x»/«*»: два диагональных штриха, сильно пересекающиеся
                // по обеим осям (X-крест) — один символ. Плоские и вертикальные
                // боксы исключены (это «+» и «=», правила 1-2).
                boolean aDiag = (double) wa / ha >= 0.4 && (double) wa / ha <= 2.5;
                boolean bDiag = (double) wb / hb >= 0.4 && (double) wb / hb <= 2.5;
                if (aDiag && bDiag
                        && ovX >= 0.4 * Math.min(wa, wb)
                        && ovY >= 0.4 * Math.min(ha, hb)) {
                    if (DEBUG_MERGE) System.err.println("rule3x merge " + a[0] + ".." + a[1]
                            + "/" + a[2] + ".." + a[3] + " + " + b[0] + ".." + b[1]
                            + "/" + b[2] + ".." + b[3]);
                    mergeAt(boxes, i);
                    changed = true;
                    break;
                }
            }
        }
    }

    /** Объединяет соседние боксы i и i+1, помечая результат как склеенный. */
    private static void mergeAt(List<int[]> boxes, int i) {
        mergeTwo(boxes, i, i + 1);
    }

    /** Объединяет два бокса в один (объединённая рамка, флаг «склеен»). */
    private static void mergeTwo(List<int[]> boxes, int i, int j) {
        int[] a = boxes.get(i), b = boxes.get(j);
        int[] u = new int[]{
                Math.min(a[0], b[0]), Math.max(a[1], b[1]),
                Math.min(a[2], b[2]), Math.max(a[3], b[3]), 1};
        int keep = Math.min(i, j), drop = Math.max(i, j);
        boxes.set(keep, u);
        boxes.remove(drop);
    }

    /**
     * Добавляет фрагмент строки в результат; если фрагмент непропорционально
     * широкий (слипшиеся символы), режет его по самому «тонкому» столбцу
     * в средней части и обрабатывает половины рекурсивно.
     */
    private static void splitWide(BufferedImage src, int[] columnFill,
                                  int x1, int x2, int canvasH, List<BufferedImage> out) {
        BufferedImage frag = src.getSubimage(x1, 0, x2 - x1 + 1, canvasH);
        BufferedImage cropped = cropToContent(frag);
        if (cropped == null) return;

        // тонкая широкая полоса — это тире/минус, резать нельзя
        // (18 = толщина пера с антиалиасинговой каймой)
        if (cropped.getHeight() <= 18) {
            out.add(cropped);
            return;
        }

        double aspect = cropped.getWidth() / (double) cropped.getHeight();
        if (aspect <= 1.7 || (x2 - x1) < 10) {
            out.add(cropped);
            return;
        }

        // ищем самый тонкий столбец в средней трети фрагмента
        int lo = x1 + (x2 - x1) / 3;
        int hi = x2 - (x2 - x1) / 3;
        int best = -1, bestFill = Integer.MAX_VALUE;
        for (int x = lo; x <= hi; x++) {
            if (columnFill[x] < bestFill) {
                bestFill = columnFill[x];
                best = x;
            }
        }
        if (best < 0 || best <= x1 || best >= x2) {
            out.add(cropped);
            return;
        }

        splitWide(src, columnFill, x1, best, canvasH, out);
        splitWide(src, columnFill, best + 1, x2, canvasH, out);
    }
}