package raspoznanieteksta;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Двумерный разбор формулы «как в Word»:
 * - дробная черта (широкая плоская полоса) + содержимое над и под ней → «(числ)/(знам)»;
 * - радикал: галочка + черта, под которой стоит подкоренное выражение → «√(…)»;
 * - маленький бокс над базой → степень «base^(exp)»;
 * - маленький бокс под базой → индекс «base_(sub)»;
 * - остальное — линейная последовательность символов.
 *
 * Вход — боксы ШТРИХОВ холста (ImageProcessor.segmentStrokeInk): касание штрихов
 * не сливает символы. Штрихи одной буквы («π», «t»), нарисованные с отрывом пера,
 * группируются в один глиф — но только после того, как найдены черты дробей
 * и радикалов и отцеплены степени/индексы.
 *
 * Результат — линейная строка, которую MathMlBuilder превращает в MathML
 * для редактора уравнений Word.
 */
public final class FormulaLayout {

    private FormulaLayout() {}

    /** Ответ движков на один фрагмент. */
    public static final class FragmentResult {
        public final String label;
        public final String nn;
        public final String knn;

        public FragmentResult(String label, String nn, String knn) {
            this.label = label;
            this.nn = nn;
            this.knn = knn;
        }
    }

    public static final class ParseResult {
        public final String linear;   // линейная строка со скобками-структурой
        public final String nnLine;   // ответы нейросети в порядке чтения
        public final String knnLine;  // ответы kNN в порядке чтения
        public final boolean structured; // была ли 2D-структура (дроби/степени/индексы/радикалы)
        /** Картинки глифов в порядке чтения — заполнено для линейной строки (structured == false). */
        public final List<BufferedImage> glyphs;

        ParseResult(String linear, String nnLine, String knnLine, boolean structured,
                    List<BufferedImage> glyphs) {
            this.linear = linear;
            this.nnLine = nnLine;
            this.knnLine = knnLine;
            this.structured = structured;
            this.glyphs = glyphs;
        }
    }

    /** Порог «дробной черты»: отношение ширины к высоте. */
    private static final double BAR_ASPECT = 2.2;
    /** Порог «маленького» бокса (степень/индекс) относительно базы. */
    private static final double SMALL_RATIO = 0.7;
    /** Минимальное перекрытие штрихов по горизонтали, чтобы считать их одним глифом. */
    private static final double GLYPH_OVERLAP = 0.25;
    /** Метки, которыми классификатор называет голую галочку радикала. */
    private static final Set<String> CHECK_LIKE = Set.of("√", "v", "u", "y");

    /**
     * Единая точка разбора содержимого холста.
     *
     * Формульный режим — по штрихам с 2D-структурой. Текстовые режимы (цифры,
     * буквы) — колонковая сегментация растра: там структуры нет, зато буквы
     * часто рисуются несколькими штрихами, и колонковая проекция собирает их
     * в один символ.
     */
    public static ParseResult parseLine(BufferedImage raster,
                                        List<ImageProcessor.Polyline> strokes,
                                        int width, int height,
                                        boolean formulaMode,
                                        Function<ImageProcessor.Box, FragmentResult> rec) {
        if (formulaMode) {
            return parseBoxes(ImageProcessor.segmentStrokeInk(strokes, width, height), rec);
        }
        Region r = new Region();
        List<BufferedImage> glyphs = new ArrayList<>();
        for (BufferedImage g : ImageProcessor.segmentSymbols(raster, 3)) {
            // текстовый режим: рамка не используется (глиф и есть весь фрагмент)
            FragmentResult fr = rec.apply(new ImageProcessor.Box(
                    0, 0, g.getWidth() - 1, g.getHeight() - 1, g, 0, 0));
            r.append(fr.label, fr.nn, fr.knn);
            glyphs.add(g);
        }
        return new ParseResult(r.linear, r.nn, r.knn, false, glyphs);
    }

    /** Разбор готовых боксов (сегментация по ШТРИХАМ холста). */
    public static ParseResult parseBoxes(List<ImageProcessor.Box> boxes,
                                         Function<ImageProcessor.Box, FragmentResult> rec) {
        boxes.sort(Comparator.comparingInt(b -> b.x1));
        Map<ImageProcessor.Box, FragmentResult> cache = new HashMap<>();
        List<ImageProcessor.Box> leaves = new ArrayList<>();
        Region r = parseRegion(boxes, cache, leaves, rec);
        List<BufferedImage> glyphs = new ArrayList<>();
        if (!r.structured) {
            for (ImageProcessor.Box b : leaves) glyphs.add(b.image);
        }
        return new ParseResult(r.linear, r.nn, r.knn, r.structured, glyphs);
    }

    // ============ разбор области ============

    private static final class Region {
        String linear = "";
        String nn = "";
        String knn = "";
        boolean structured = false;

        void append(String lin, String nnS, String knnS) {
            linear += lin;
            nn += nnS;
            knn += knnS;
        }
    }

    /** Элемент области: глиф (один или несколько штрихов) либо готовая 2D-конструкция. */
    private static final class Item {
        final int x;
        final String linear;
        final String nn;
        final String knn;
        final ImageProcessor.Box box; // null для готовых конструкций
        final boolean structured;

        Item(int x, String linear, String nn, String knn,
             ImageProcessor.Box box, boolean structured) {
            this.x = x;
            this.linear = linear;
            this.nn = nn;
            this.knn = knn;
            this.box = box;
            this.structured = structured;
        }
    }

    private static Region parseRegion(List<ImageProcessor.Box> boxes,
                                      Map<ImageProcessor.Box, FragmentResult> cache,
                                      List<ImageProcessor.Box> leaves,
                                      Function<ImageProcessor.Box, FragmentResult> rec) {
        Region out = new Region();
        if (boxes.isEmpty()) return out;

        // --- 1) дробные черты и радикалы: готовые конструкции с x-позицией ---
        List<ImageProcessor.Box> bars = new ArrayList<>();
        for (ImageProcessor.Box b : boxes) {
            if (!b.used && b.aspect() >= BAR_ASPECT) bars.add(b);
        }
        bars.sort(Comparator.comparingInt(b -> b.x1));

        List<Item> items = new ArrayList<>();
        for (ImageProcessor.Box bar : bars) {
            if (bar.used) continue;

            // Черта бывает двух видов:
            // 1) ТОНКАЯ (высота ≤ 14) — отдельная черта дроби/радикала,
            //    линия черты — середина бокса;
            // 2) «ПРИКЛЕЕННАЯ К ВЕРХУ» высокого бокса — соединённый радикал:
            //    галочка+черта нарисованы одним штрихом, черта — верхние строки
            //    бокса. Метка бокса не важна (√ и «5» совпадают по форме).
            boolean thin = bar.height() <= 14;
            int lineY;
            if (thin) {
                lineY = (bar.y1 + bar.y2) / 2;
            } else {
                int barBottom = singleTopBarBottom(bar.image, 0.55);
                if (barBottom < 0) continue;
                lineY = bar.imgY + barBottom / 2;
            }

            // Клетки дроби: глиф относится к числителю или знаменателю по
            // положению своего ЦЕНТРА относительно линии черты. Строгого
            // «целиком выше/ниже» недостаточно: числитель часто стоит прямо
            // на черте, а рамки соседних штрихов соприкасаются.
            List<ImageProcessor.Box> num = new ArrayList<>();
            List<ImageProcessor.Box> den = new ArrayList<>();
            // в клетки попадают и вложенные дробные черты — рекурсивный разбор
            // обработает их как дроби; исключена только сама черта
            for (ImageProcessor.Box b : boxes) {
                if (b == bar || b.used) continue;
                int ov = bar.overlapX(b);
                if (ov < 0.3 * b.width()) continue;
                int cy = (b.y1 + b.y2) / 2;
                if (cy < lineY) num.add(b);
                else if (cy > lineY) den.add(b);
            }

            if (!num.isEmpty() && !den.isEmpty()) {
                // дробь (черта посередине между содержимым)
                Region n = parseRegion(num, cache, leaves, rec);
                Region d = parseRegion(den, cache, leaves, rec);
                bar.used = true;
                for (ImageProcessor.Box b : num) b.used = true;
                for (ImageProcessor.Box b : den) b.used = true;
                items.add(new Item(bar.x1, "(" + n.linear + ")/(" + d.linear + ")",
                        n.nn + d.nn, n.knn + d.knn, null, true));
            } else if (num.isEmpty() && !den.isEmpty()) {
                // только содержимое снизу — радикал:
                // а) тонкая черта: слева вплотную высокая «галочка» корня;
                // б) приклеенная к верху высокого бокса — сам бокс и есть радикал
                if (thin) {
                    // галочку проверяем и по форме (высокая), и по метке: буква,
                    // стоящая слева от черты π или z, радикалом не является
                    ImageProcessor.Box rootBox = nearestLeft(b -> {
                        if (b.height() < 2.0 * bar.height()) return false;
                        return CHECK_LIKE.contains(rec.apply(b).label);
                    }, bar, boxes);
                    if (rootBox != null) {
                        Region d = parseRegion(den, cache, leaves, rec);
                        bar.used = true;
                        rootBox.used = true;
                        for (ImageProcessor.Box b : den) b.used = true;
                        items.add(new Item(rootBox.x1, "√(" + d.linear + ")",
                                d.nn, d.knn, null, true));
                    }
                    // иначе это просто минус — останется линейным символом
                } else {
                    // соединённый радикал: сам бокс — «галочка + черта»,
                    // содержимое под чертой — подкоренное выражение
                    Region d = parseRegion(den, cache, leaves, rec);
                    bar.used = true;
                    for (ImageProcessor.Box b : den) b.used = true;
                    items.add(new Item(bar.x1, "√(" + d.linear + ")",
                            d.nn, d.knn, null, true));
                }
            }
        }

        // --- 2) оставшиеся штрихи группируются в глифы ---
        List<ImageProcessor.Box> rest = new ArrayList<>();
        for (ImageProcessor.Box b : boxes) {
            if (!b.used) rest.add(b);
        }
        for (ImageProcessor.Box g : groupGlyphParts(rest)) {
            items.add(new Item(g.x1, null, null, null, g, false));
        }
        items.sort(Comparator.comparingInt(it -> it.x));

        // --- 3) степени/индексы: цепочки мелких глифов справа от базы ---
        boolean[] emitted = new boolean[items.size()];
        int i = 0;
        while (i < items.size()) {
            if (emitted[i]) { i++; continue; }
            Item it = items.get(i);
            if (it.box == null) { // готовая конструкция (дробь/радикал)
                out.append(it.linear, it.nn, it.knn);
                out.structured |= it.structured;
                emitted[i] = true;
                i++;
                continue;
            }

            // цепочка мелких боксов справа от базы
            List<ImageProcessor.Box> sup = new ArrayList<>();
            List<ImageProcessor.Box> sub = new ArrayList<>();
            List<Integer> attachedIdx = new ArrayList<>();
            int j = i + 1;
            while (j < items.size()) {
                Item cand = items.get(j);
                if (emitted[j] || cand.box == null) { j++; continue; }
                ImageProcessor.Box cb = cand.box;
                if (cb.height() > SMALL_RATIO * it.box.height()) break;
                if (cb.x1 < it.box.x1 - 0.1 * it.box.width()) break;
                if (cb.x1 - it.box.x2 > 1.2 * it.box.width()) break;
                if (cb.y2 <= it.box.y1 + 0.55 * it.box.height()) {
                    sup.add(cb);
                    attachedIdx.add(j);
                } else if (cb.y1 >= it.box.y2 - 0.55 * it.box.height()) {
                    sub.add(cb);
                    attachedIdx.add(j);
                } else {
                    break;
                }
                j++;
            }

            Region baseR = recognizeBox(it.box, cache, leaves, rec);
            out.append(baseR.linear, baseR.nn, baseR.knn);
            emitted[i] = true;

            // радикал «√»: подкоренное выражение — СЛЕДУЮЩИЙ элемент
            // (дробь, скобочная группа или символ)
            if (baseR.linear.equals("√") && i + 1 < items.size() && !emitted[i + 1]) {
                Item rad = items.get(i + 1);
                emitted[i + 1] = true;
                out.structured = true;
                out.append("√(" + rad.linear + ")", rad.nn, rad.knn);
                i += 2;
                continue;
            }

            if (!sup.isEmpty()) {
                Region e = parseRegion(sup, cache, leaves, rec);
                // степень/индекс — буквы или цифры; одиночный знак (точка,
                // запятая, оператор) это самостоятельный символ, не показатель
                if (isNotExponent(e.linear)) {
                    out.append(e.linear, e.nn, e.knn);
                } else {
                    out.structured = true;
                    out.append("^(" + e.linear + ")", e.nn, e.knn);
                }
            }
            if (!sub.isEmpty()) {
                Region s = parseRegion(sub, cache, leaves, rec);
                if (isNotExponent(s.linear)) {
                    out.append(s.linear, s.nn, s.knn);
                } else {
                    out.structured = true;
                    out.append("_(" + s.linear + ")", s.nn, s.knn);
                }
            }
            for (int idx : attachedIdx) emitted[idx] = true;
            i++;
        }

        return out;
    }

    /**
     * Группировка штрихов одного глифа: рамки заметно перекрываются по
     * горизонтали (перекладина «П» или «π» накрывает обе стойки), и при этом
     * пара не похожа на «база + степень/индекс».
     */
    private static List<ImageProcessor.Box> groupGlyphParts(List<ImageProcessor.Box> rest) {
        List<ImageProcessor.Box> groups = new ArrayList<>(rest);
        boolean changed = true;
        while (changed) {
            changed = false;
            outer:
            for (int a = 0; a < groups.size(); a++) {
                for (int b = a + 1; b < groups.size(); b++) {
                    ImageProcessor.Box p = groups.get(a), q = groups.get(b);
                    int ovX = p.overlapX(q);
                    boolean sameGlyph = ovX >= GLYPH_OVERLAP * Math.min(p.width(), q.width())
                            && !scriptPair(p, q) && !scriptPair(q, p);
                    if (sameGlyph) {
                        ImageProcessor.Box u = p.union(q);
                        groups.remove(b);
                        groups.set(a, u);
                        changed = true;
                        break outer;
                    }
                }
            }
        }
        groups.sort(Comparator.comparingInt(g -> g.x1));
        return groups;
    }

    /**
     * Похоже ли на «cand — степень или индекс базы base»: cand заметно меньше,
     * стоит выше (ниже) середины базы и в основном СБОКУ от неё, а не поверх.
     * Перекладина «π» накрывает стойку целиком — это не степень.
     */
    private static boolean scriptPair(ImageProcessor.Box base, ImageProcessor.Box cand) {
        if (cand.height() > SMALL_RATIO * base.height()) return false;
        boolean above = cand.y2 <= base.y1 + 0.5 * base.height();
        boolean below = cand.y1 >= base.y2 - 0.5 * base.height();
        if (!above && !below) return false;
        return base.overlapX(cand) <= 0.5 * base.width();
    }

    /**
     * Строка картинки сразу под верхней чертой (широкая горизонтальная полоса
     * чернил в верхних 35% строк). -1, если такой полосы нет либо ниже есть
     * ещё одна: две полосы — это «=», а не радикал.
     */
    private static int singleTopBarBottom(BufferedImage img, double ratio) {
        int w = img.getWidth(), h = img.getHeight();
        int last = -1;
        for (int y = 0; y < Math.max(1, h * 35 / 100); y++) {
            if (longestRun(img, y) >= ratio * w) last = y;
        }
        if (last < 0) return -1;
        for (int y = last + 1; y < h; y++) {
            if (longestRun(img, y) >= ratio * w) return -1;
        }
        return last + 1;
    }

    /** Длина самой длинной непрерывной полосы чернил в строке. */
    private static int longestRun(BufferedImage img, int y) {
        int run = 0, best = 0;
        for (int x = 0; x < img.getWidth(); x++) {
            if (((img.getRGB(x, y) >>> 24) & 0xff) > 10) {
                run++;
                if (run > best) best = run;
            } else {
                run = 0;
            }
        }
        return best;
    }

    /** Степень/индекс должен быть буквой или цифрой (возможно, в скобках). */
    private static boolean isNotExponent(String linear) {
        if (linear.isEmpty()) return true;
        String inner = linear;
        if (inner.startsWith("(") && inner.endsWith(")") && inner.length() >= 2) {
            inner = inner.substring(1, inner.length() - 1);
        }
        if (inner.length() == 1) return !Character.isLetterOrDigit(inner.charAt(0));
        // "x+1", "-1", "2,5" — содержательные выражения, оставляем степенью
        return inner.matches(".*[0-9a-z].*") ? false : true;
    }

    /** Ближайший бокс слева от черты, удовлетворяющий условию. */
    private static ImageProcessor.Box nearestLeft(
            Predicate<ImageProcessor.Box> test,
            ImageProcessor.Box bar, List<ImageProcessor.Box> boxes) {
        ImageProcessor.Box best = null;
        for (ImageProcessor.Box b : boxes) {
            if (b == bar || b.used || b.aspect() >= BAR_ASPECT) continue;
            // бокс начинается у уровня черты (вершина галочки ≈ черта):
            // допуск — половина высоты самого бокса
            if (b.y1 > bar.y2) continue;
            if (b.y1 < bar.y1 - 0.5 * b.height()) continue;
            // черта начинается у вершины галочки; небольшой заход черты на
            // галочку (до двух толщин пера) — нормально
            int gap = bar.x1 - b.x2;
            if (gap < -12 || gap > Math.max(15, 3.0 * Math.max(1, bar.height()))) continue;
            if (best == null || b.x2 > best.x2) best = b;
        }
        return best != null && test.test(best) ? best : null;
    }

    private static Region recognizeBox(ImageProcessor.Box box,
                                       Map<ImageProcessor.Box, FragmentResult> cache,
                                       List<ImageProcessor.Box> leaves,
                                       Function<ImageProcessor.Box, FragmentResult> rec) {
        FragmentResult fr = cache.computeIfAbsent(box, b -> rec.apply(b));
        leaves.add(box);
        Region r = new Region();
        r.append(fr.label, fr.nn, fr.knn);
        return r;
    }
}
