package formulagen;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// проверки панели блоков (без экрана): формула показывается блоками, блок
// добавляется в конец формулы или в поле с курсором, правки сообщаются
// слушателю, блок удаляется и перетаскивается на другое место
class BlockPanelTest {

    private static BlockPanel shown(String syntax) {
        BlockPanel panel = new BlockPanel();
        panel.showFormula(Parser.parse(syntax));
        layout(panel, 900);
        return panel;
    }

    // пункт ленты или палитры символов по типу блока и варианту
    private static Block.Template template(Block.Kind kind, String variant) {
        return RibbonTest.everyTemplate().stream()
                .filter(t -> t.kind() == kind && t.variant().equals(variant))
                .findFirst().orElseThrow();
    }

    private static Ast.Row canon(String syntax) {
        return RoundTripTest.canon(Parser.parse(syntax));
    }

    // раскладывает панель — как на экране при ширине полотна width
    private static void layout(BlockPanel panel, int width) {
        if (panel.getScene() == null) Fx.scene(panel, width, 600);
        else Fx.place(panel.getScene());
    }

    private static TextField firstField(BlockPanel panel) {
        List<TextField> fields = panel.fieldNodes();
        assertTrue(!fields.isEmpty(), "на панели нет текстового поля");
        return fields.get(0);
    }

    // первое поле с таким текстом
    private static TextField field(BlockPanel panel, String text) {
        return panel.fieldNodes().stream().filter(f -> f.getText().equals(text)).findFirst()
                .orElseThrow(() -> new AssertionError("на панели нет поля «" + text + "»"));
    }

    // тексты всех полей в порядке следования
    private static List<String> texts(List<Node> roots) {
        List<String> out = new ArrayList<>();
        for (Node root : roots) {
            for (TextField f : Fx.all(root, n -> n instanceof TextField).stream().map(n -> (TextField) n).toList()) out.add(f.getText());
        }
        return out;
    }

    // границы элемента в координатах полотна
    private static Rectangle2D bounds(BlockPanel panel, Node node) {
        return panel.bounds(node);
    }

    // точка на середине высоты элемента: side = 0 — у его левого края, 1 — у правого
    private static Point2D on(BlockPanel panel, Node node, double side) {
        Rectangle2D r = bounds(panel, node);
        return new Point2D(r.getMinX() + r.getWidth() * side, r.getMinY() + r.getHeight() / 2);
    }

    // первая конструкция слота (не текстовое поле)
    private static Block construct(Block.Slot slot) {
        return slot.items.stream().filter(b -> b.kind != Block.Kind.TEXT).findFirst().orElseThrow();
    }

    @Test
    void блоки_повторяют_формулу() {
        String[] formulas = {
                "frac{-b pm sqrt{b^2 - 4ac}}{2a}", "lim_{x to 0} sin(x)/x", "x_1^2 + bar{y}",
                "frac{frac{a}{b} + root{3}{x}}{int_0^1 x^2 dx + lim_{x to 0} sin(x)}"};
        Fx.run(() -> {
            for (String syntax : formulas) {
                assertEquals(canon(syntax), shown(syntax).formula(), syntax);
            }
        });
    }

    @Test
    void лента_повторяет_группы_вкладки_уравнение_в_word() {
        assertEquals(List.of("Дробь", "Индекс", "Корень", "Интеграл", "Крупный оператор", "Скобка", "Функция",
                "Диакритические знаки", "Предел и логарифм", "Оператор", "Матрица"), Block.GROUPS);
        long kinds = Block.TEMPLATES.stream().map(Block.Template::kind).distinct().count();
        assertEquals(Block.Kind.values().length, kinds, "у каждого типа блока должен быть пункт ленты");
    }

    @Test
    void блок_без_курсора_добавляется_в_конец_формулы() {
        Fx.run(() -> {
            BlockPanel panel = shown("x + 1");
            panel.insert(template(Block.Kind.FRAC, ""));
            assertEquals(canon("x + 1 frac{}{}"), panel.formula());
            panel.insert(template(Block.Kind.SQRT, ""));
            assertEquals(canon("x + 1 frac{sqrt{}}{}"), panel.formula()); // курсор в первом пустом слоте — числителе
        });
    }

    @Test
    void текст_поля_с_курсором_переходит_внутрь_блока() {
        Fx.run(() -> {
            BlockPanel panel = shown("x");
            panel.focusField(0);
            panel.insert(template(Block.Kind.POWER, ""));
            assertEquals(canon("x^{}"), panel.formula()); // «икс» + Степень → икс в основании

            panel = shown("b - 4ac");
            panel.focusField(0);
            panel.insert(template(Block.Kind.SQRT, ""));
            assertEquals(canon("sqrt{b - 4ac}"), panel.formula());
        });
    }

    @Test
    void большой_оператор_забирает_остаток_слота_в_своё_выражение() {
        Fx.run(() -> {
            BlockPanel panel = shown("sqrt{a} + 1");
            panel.focusField(0); // поле перед корнем
            panel.insert(template(Block.Kind.INTEGRAL, "\u222B"));
            assertEquals(canon("int_{}^{} sqrt{a} + 1"), panel.formula());
        });
    }

    @Test
    void символ_дописывается_в_поле_с_курсором() {
        Fx.run(() -> {
            BlockPanel panel = shown("2");
            panel.focusField(0);
            panel.insert(template(Block.Kind.TEXT, "pi"));
            assertEquals(canon("2pi"), panel.formula());
            panel.insert(template(Block.Kind.TEXT, "+"));
            assertEquals(canon("2pi +"), panel.formula());
        });
    }

    @Test
    void слушатель_узнаёт_о_правках_блоков() {
        Fx.run(() -> {
            BlockPanel panel = shown("x");
            AtomicInteger changes = new AtomicInteger();
            panel.onChange(changes::incrementAndGet);
            panel.insert(template(Block.Kind.FRAC, ""));
            assertEquals(1, changes.get());

            TextField field = firstField(panel);
            field.setText("abc"); // замена текста — одно событие
            assertEquals(2, changes.get());
            assertEquals(canon("abc frac{}{}"), panel.formula());
        });
    }

    @Test
    void крестик_удаляет_блок() {
        Fx.run(() -> {
            BlockPanel panel = shown("frac{a}{b} + 1");
            Button remove = (Button) Fx.all(panel, n -> n instanceof Button b && "\u00D7".equals(b.getText())).get(0);
            assertNotNull(remove, "у блока нет кнопки «×»");
            remove.fire();
            assertEquals(canon("+ 1"), panel.formula());
        });
    }

    @Test
    void панель_раскладывается_без_экрана() {
        Fx.run(() -> {
            String syntax = "frac{frac{a}{b} + root{3}{x}}{int_0^1 x^2 dx + lim_{x to 0} sin(x)}";
            BlockPanel panel = shown(syntax);
            layout(panel, 900);
            int count = 0;
            for (Node c : panel.canvasItems()) {
                count++;
                assertTrue(c.getLayoutBounds().getWidth() > 0 && c.getLayoutBounds().getHeight() > 0, "пустой блок: " + c);
            }
            assertTrue(count >= 2, "на панели нет блоков");
            assertEquals(canon(syntax), panel.formula());
        });
    }

    // --- курсор после правки блоков ---

    @Test
    void после_вставки_и_удаления_блока_текст_в_поле_не_выделяется() {
        Fx.run(() -> {
            BlockPanel panel = shown("x");
            panel.focusField(0);
            panel.insert(template(Block.Kind.TEXT, "alpha")); // символ из палитры «Ещё»
            TextField field = firstField(panel);
            assertEquals("x alpha", field.getText());
            assertEquals(0, field.getSelection().getLength(),
                    "вставленное выделено — следующая нажатая клавиша заменит весь текст поля");
            assertEquals(field.getText().length(), field.getCaretPosition(), "курсор должен стоять в конце поля");

            // то же после удаления блока: курсор переходит в поле перед ним, а не в пустое
            panel = shown("x + sqrt{a}");
            Button remove = (Button) Fx.all(panel, n -> n instanceof Button b && "\u00D7".equals(b.getText())).get(0);
            remove.fire();
            field = firstField(panel);
            assertEquals("x +", field.getText());
            assertEquals(0, field.getSelection().getLength(), "поле перед удалённым блоком выделено целиком");
        });
    }

    @Test
    void набранное_в_последнем_поле_не_прячется_за_интегралом() {
        Fx.run(() -> {
            BlockPanel panel = shown("sqrt{a} 5");
            panel.focusField(0); // пустое поле перед корнем
            panel.insert(template(Block.Kind.INTEGRAL, "\u222B"));
            assertEquals(canon("int sqrt{a} 5"), panel.formula());
            assertEquals(List.of("", "", "", "", "a", "5"), texts(panel.canvasItems())); // «5» показано в выражении интеграла
        });
    }

    @Test
    void предел_забирает_остаток_строки_в_своё_выражение() {
        Fx.run(() -> {
            BlockPanel panel = shown("sqrt{a} + 1");
            panel.focusField(0); // поле перед корнем
            panel.insert(template(Block.Kind.LIM, ""));
            assertEquals(canon("lim sqrt{a} + 1"), panel.formula());
        });
    }

    // --- перетаскивание блоков ---

    @Test
    void блок_переносится_из_одного_слота_в_другой() {
        Fx.run(() -> {
            BlockPanel panel = shown("frac{2x^2}{y}");
            Block fraction = construct(panel.root());
            Block power = construct(fraction.slots.get(0)); // x^2 в числителе
            AtomicInteger changes = new AtomicInteger();
            panel.onChange(changes::incrementAndGet);

            panel.dragTo(power, on(panel, field(panel, "y"), 1.0)); // отпустили в знаменателе, после y
            assertEquals(canon("frac{2}{y x^{2}}"), panel.formula());
            assertEquals(1, changes.get());
        });
    }

    @Test
    void блок_переставляется_внутри_слота() {
        Fx.run(() -> {
            BlockPanel panel = shown("sqrt{x}a");

            panel.dragTo(construct(panel.root()), on(panel, field(panel, "a"), 0.9)); // после a
            assertEquals(canon("a sqrt{x}"), panel.formula());

            layout(panel, 900);
            panel.dragTo(construct(panel.root()), on(panel, field(panel, "a"), 0.1)); // перед a
            assertEquals(canon("sqrt{x} a"), panel.formula());
        });
    }

    @Test
    void блок_не_встаёт_внутрь_себя() {
        Fx.run(() -> {
            BlockPanel panel = shown("frac{sqrt{x}}{a}");
            Block fraction = construct(panel.root());
            Block sqrt = construct(fraction.slots.get(0));
            AtomicInteger changes = new AtomicInteger();
            panel.onChange(changes::incrementAndGet);

            assertNull(panel.dropAt(fraction, on(panel, panel.frame(sqrt), 0.5)), "дробь — в собственный числитель");
            assertNull(panel.dropAt(sqrt, on(panel, field(panel, "x"), 0.5)), "корень — в собственное выражение");
            assertNull(panel.dropAt(fraction.slots.get(0).items.get(0), on(panel, field(panel, "a"), 0.5)), "поле не тащат");
            panel.dragTo(fraction, on(panel, panel.frame(sqrt), 0.5));
            assertEquals(canon("frac{sqrt{x}}{a}"), panel.formula());
            assertEquals(0, changes.get());
        });
    }

    @Test
    void блок_отпущенный_на_своём_месте_ничего_не_меняет() {
        Fx.run(() -> {
            BlockPanel panel = shown("a + frac{b}{c} + 1");
            Block fraction = construct(panel.root());
            AtomicInteger changes = new AtomicInteger();
            panel.onChange(changes::incrementAndGet);

            assertNull(panel.dropAt(fraction, on(panel, panel.frame(fraction), 0.3)), "на самом себе");
            panel.dragTo(fraction, on(panel, panel.frame(fraction), 0.3));
            assertEquals(canon("a + frac{b}{c} + 1"), panel.formula());
            assertEquals(0, changes.get());
        });
    }

    @Test
    void блок_за_интегралом_уходит_в_конец_его_выражения() {
        Fx.run(() -> {
            BlockPanel panel = shown("sqrt{x}int_0^1 t dt");
            List<Block> constructs = panel.root().items.stream().filter(b -> b.kind != Block.Kind.TEXT).toList();
            // отпустили на шапке интеграла — правее его знака и всех пределов
            Rectangle2D header = bounds(panel, panel.frame(constructs.get(1)));
            panel.dragTo(constructs.get(0), new Point2D(header.getMaxX() - 40, header.getMinY() + 6));
            assertEquals(canon("int_0^1 t dt sqrt{x}"), panel.formula());
        });
    }

    @Test
    void интеграл_переносится_в_другой_слот_вместе_с_выражением() {
        Fx.run(() -> {
            BlockPanel panel = shown("frac{a}{b}int_0^1 x dx");
            List<Block> constructs = panel.root().items.stream().filter(b -> b.kind != Block.Kind.TEXT).toList();
            panel.dragTo(constructs.get(1), on(panel, field(panel, "a"), 0.5)); // в числитель
            assertEquals(canon("frac{a int_0^1 x dx}{b}"), panel.formula());
        });
    }

    @Test
    void интеграл_не_встаёт_в_собственное_выражение() {
        Fx.run(() -> {
            BlockPanel panel = shown("a int_0^1 x dx");
            Block integral = construct(panel.root());
            AtomicInteger changes = new AtomicInteger();
            panel.onChange(changes::incrementAndGet);

            Point2D belowFormula = new Point2D(600, 300); // конец слота формулы — за интегралом, то есть в его же выражении
            assertNull(panel.dropAt(integral, belowFormula));
            panel.dragTo(integral, belowFormula);
            assertEquals(canon("a int_0^1 x dx"), panel.formula());
            assertEquals(0, changes.get());
        });
    }

    // случайные формулы, случайные перестановки: блоки не теряются и не задваиваются, слоты остаются целыми
    @Test
    void случайные_перестановки_не_теряют_блоки() {
        Fx.run(() -> {
            Random random = new Random(20261213L);
            List<String> broken = new ArrayList<>();
            int moves = 0;
            for (int round = 0; round < 60 && broken.isEmpty(); round++) {
                BlockPanel panel = new BlockPanel();
                List<Block> before = new ArrayList<>();
                do { // формула должна содержать хоть одну конструкцию
                    panel.showFormula(Blocks.formula(Blocks.of(new Ast.Row(List.of(RoundTripTest.randomNode(random, 3))))));
                    before = constructs(panel.root());
                } while (before.isEmpty());
                Fx.scene(panel, 700, 600);

                for (int step = 0; step < 8 && broken.isEmpty(); step++) {
                    layout(panel, 700);
                    List<Block> blocks = constructs(panel.root());
                    Block block = blocks.get(random.nextInt(blocks.size()));
                    Point2D where = new Point2D(random.nextInt(700), random.nextInt(600));
                    Ast.Row was = panel.formula();
                    boolean moved = panel.dropAt(block, where) != null;
                    panel.dragTo(block, where);
                    moves++;

                    List<Block> after = constructs(panel.root());
                    String problem = slotProblem(panel.root());
                    if (problem != null) broken.add(problem + " в «" + SynGen.toSyntax(panel.formula()) + "»");
                    if (!sameBlocks(before, after)) broken.add("блоки «" + block.kind + "» при переносе в " + where);
                    if (!moved && !was.equals(panel.formula())) broken.add("формула изменилась без перестановки");
                    if (!panel.formula().equals(Blocks.formula(Blocks.of(panel.formula())))) {
                        broken.add("формула не переживает повторный показ: «" + SynGen.toSyntax(panel.formula()) + "»");
                    }
                    before = after;
                }
            }
            assertTrue(moves > 300, "слишком мало перестановок: " + moves);
            assertEquals(List.of(), broken);
        });
    }

    // все конструкции формулы — блоки слота и всех блоков внутри него
    private static List<Block> constructs(Block.Slot slot) {
        List<Block> out = new ArrayList<>();
        for (Block b : slot.items) {
            if (b.kind == Block.Kind.TEXT) continue;
            out.add(b);
            for (Block.Slot inner : b.slots) out.addAll(constructs(inner));
        }
        return out;
    }

    // те же блоки в том же количестве (каждый ровно один раз)
    private static boolean sameBlocks(List<Block> a, List<Block> b) {
        Map<Block, Integer> counts = new HashMap<>();
        for (Block block : a) counts.merge(block, 1, Integer::sum);
        for (Block block : b) counts.merge(block, -1, Integer::sum);
        return counts.values().stream().allMatch(count -> count == 0);
    }

    // нарушение устройства слота или null: слот — «поле, блок, поле, …, поле», за большим оператором только пустое поле
    private static String slotProblem(Block.Slot slot) {
        List<Block> items = slot.items;
        if (items.isEmpty() || items.get(0).kind != Block.Kind.TEXT || items.get(items.size() - 1).kind != Block.Kind.TEXT) {
            return "слот «" + slot.label + "» не начинается и не заканчивается полем";
        }
        for (int i = 1; i < items.size(); i++) {
            if (items.get(i).kind == Block.Kind.TEXT && items.get(i - 1).kind == Block.Kind.TEXT) {
                return "два поля подряд в слоте «" + slot.label + "»";
            }
            if (items.get(i - 1).kind.consumesRest() && (i < items.size() - 1 || !items.get(i).text.isBlank())) {
                return "за большим оператором в слоте «" + slot.label + "» что-то есть";
            }
        }
        for (Block b : items) {
            for (Block.Slot inner : b.slots) {
                String problem = slotProblem(inner);
                if (problem != null) return problem;
            }
        }
        return null;
    }
}
