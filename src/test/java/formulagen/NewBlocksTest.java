package formulagen;

import org.junit.jupiter.api.Test;

import javax.swing.JComponent;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Новые блоки на панели (без экрана): матрица с клетками-полями, функция с
 * именем, основанием и аргументом, индекс без основания, масштаб блоков.
 */
class NewBlocksTest {

    /** Первая конструкция формулы (не текстовое поле). */
    private static Block construct(BlockPanel panel) {
        return panel.root().items.stream().filter(b -> b.kind != Block.Kind.TEXT).findFirst().orElseThrow();
    }

    /** Тексты всех полей контейнера в порядке следования. */
    private static List<String> texts(Container container) {
        List<String> out = new ArrayList<>();
        for (Component c : container.getComponents()) {
            if (c instanceof JTextField f) out.add(f.getText());
            if (c instanceof Container inner) out.addAll(texts(inner));
        }
        return out;
    }

    private static Component find(Container container, Predicate<Component> test) {
        for (Component c : container.getComponents()) {
            if (test.test(c)) return c;
            if (c instanceof Container inner) {
                Component found = find(inner, test);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Раскладывает панель и всё внутри неё при ширине полотна width. */
    private static void layout(BlockPanel panel, int width) {
        JComponent canvas = (JComponent) panel.getViewport().getView();
        canvas.setSize(width, 600);
        layout(canvas);
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component c : container.getComponents()) {
            if (c instanceof Container inner) layout(inner);
        }
    }

    /** Границы элемента панели в координатах полотна. */
    private static Rectangle bounds(BlockPanel panel, Component component) {
        Rectangle r = new Rectangle(component.getX(), component.getY(), component.getWidth(), component.getHeight());
        for (Container p = component.getParent(); p != panel.getViewport().getView(); p = p.getParent()) {
            r.translate(p.getX(), p.getY());
        }
        return r;
    }

    @Test
    void матрица_из_ленты_показывается_клетками_и_переживает_перестройку() {
        BlockPanel panel = new BlockPanel();
        panel.insert(Block.template("Матрица 2×2"));
        Block matrix = construct(panel);
        assertEquals(Block.Kind.MATRIX, matrix.kind);
        assertEquals(4, matrix.slots.size(), "у матрицы 2×2 четыре клетки");
        assertEquals("pmatrix{, ; , }", SynGen.toSyntax(panel.formula()));
        assertEquals(List.of("", "", "", ""), texts(panel.frame(matrix)));

        matrix.slots.get(1).items.get(0).text = "frac{1}{2}";
        matrix.slots.get(2).items.get(0).text = "a + b";
        String syntax = SynGen.toSyntax(panel.formula());
        assertEquals("pmatrix{, frac{1}{2}; a + b, }", syntax);

        panel.showFormula(Parser.parse(syntax)); // перестройка по тексту описания
        Block again = construct(panel);
        assertEquals(Block.Kind.MATRIX, again.kind);
        assertEquals("Матрица 2×2", again.title());
            assertEquals(Block.Kind.FRAC, again.slots.get(1).items.get(1).kind, "в клетке — настоящий блок дроби");
        assertEquals(syntax, SynGen.toSyntax(panel.formula()));

        // другие виды из списка: скобки и размер задаются видом, определитель — с чертами
        String[][] variants = {
                {"Определитель 3×3", "vmatrix{, , ; , , ; , , }"},
                {"Матрица в [ ]", "bmatrix{, ; , }"},
                {"Матрица в { }", "Bmatrix{, ; , }"},
                {"Матрица 2×3", "pmatrix{, , ; , , }"}};
        for (String[] v : variants) {
            BlockPanel other = new BlockPanel();
            other.insert(Block.template(v[0]));
            assertEquals(v[1], SynGen.toSyntax(other.formula()), v[0]);
        }
        // следующий блок из ленты встаёт в клетку, где стоит курсор, — как и в любое поле
        BlockPanel nested = new BlockPanel();
        nested.insert(Block.template("Определитель 3×3"));
        nested.insert(Block.template("Матрица в [ ]"));
        assertEquals("vmatrix{bmatrix{, ; , }, , ; , , ; , , }", SynGen.toSyntax(nested.formula()));
    }

    @Test
    void блок_перетаскивается_в_клетку_матрицы() {
        BlockPanel panel = new BlockPanel();
        panel.showFormula(Parser.parse("frac{a}{b} + pmatrix{, ; , }"));
        layout(panel, 700);
        List<Block> blocks = panel.root().items.stream().filter(b -> b.kind != Block.Kind.TEXT).toList();
        Block fraction = blocks.get(0);
        Block matrix = blocks.get(1);
        List<Component> cells = new ArrayList<>();
        collect(panel.frame(matrix), JTextField.class, cells);
        Rectangle cell = bounds(panel, cells.get(2)); // третья клетка
        panel.dragTo(fraction, new Point(cell.x + cell.width / 2, cell.y + cell.height / 2));
        assertEquals(RoundTripTest.canon(Parser.parse("+ pmatrix{, ; frac{a}{b}, }")),
                RoundTripTest.canon(panel.formula()));
    }

    private static void collect(Container container, Class<?> type, List<Component> out) {
        for (Component c : container.getComponents()) {
            if (type.isInstance(c)) out.add(c);
            if (c instanceof Container inner) collect(inner, type, out);
        }
    }

    @Test
    void функция_из_ленты_имеет_поля_имени_основания_и_аргумента() {
        BlockPanel panel = new BlockPanel();
        panel.insert(Block.template("Логарифм с основанием"));
        Block function = construct(panel);
        assertEquals(Block.Kind.FUNCTION, function.kind);
        assertEquals(List.of("log", "2", ""), texts(panel.frame(function)));
        assertEquals("log_{2} ()", SynGen.toSyntax(panel.formula()));
        panel.insert(Block.template("Синус")); // курсор стоял в аргументе
        assertEquals("log_{2} (sin())", SynGen.toSyntax(panel.formula()));
        panel.showFormula(Parser.parse("log_{a+b}(sin(x) + 1)"));
        assertEquals("log_{a + b} (sin(x) + 1)", SynGen.toSyntax(panel.formula()));
        assertEquals(List.of("log", "a + b"), texts(panel.frame(construct(panel))).subList(0, 2));

        // блок, добавленный, когда курсор в имени функции или её основании, идёт в аргумент
        BlockPanel other = new BlockPanel();
        other.insert(Block.template("Синус"));
        assertEquals(List.of("", "sin", "", "", ""), texts((Container) other.getViewport().getView()));
        other.focusField(2); // основание — простое поле, туда блоки не кладутся
        other.insert(Block.template("Дробь"));
        assertEquals("sin(frac{}{})", SynGen.toSyntax(other.formula()));
    }

    @Test
    void неизвестное_имя_функции_сообщает_об_ошибке() {
        BlockPanel panel = new BlockPanel();
        panel.insert(Block.template("Синус"));
        construct(panel).slots.get(0).items.get(0).text = "фу";
        FormulaException error = assertThrows(FormulaException.class, panel::formula);
        assertTrue(error.getMessage().contains("Неизвестная функция"), error.getMessage());
    }

    @Test
    void индекс_без_основания_не_ломает_формулу() {
        BlockPanel panel = new BlockPanel();
        panel.insert(Block.template("Нижний индекс"));
        assertEquals(RoundTripTest.canon(Parser.parse("()_{}")), RoundTripTest.canon(panel.formula()));
        panel.showFormula(Parser.parse("()_{i}"));
        Block index = construct(panel);
        assertEquals(Block.Kind.INDEX, index.kind);
        assertEquals("", index.slots.get(0).items.get(0).text, "пустое основание остаётся пустым полем");
    }

    @Test
    void масштаб_увеличивает_поля_блоков() {
        BlockPanel panel = new BlockPanel();
        panel.showFormula(Parser.parse("frac{a}{b}"));
        JTextField field = (JTextField) find((Container) panel.getViewport().getView(), c -> c instanceof JTextField);
        assertNotNull(field);
        int normal = field.getFont().getSize();
        panel.setScale(1.5);
        JTextField larger = (JTextField) find((Container) panel.getViewport().getView(), c -> c instanceof JTextField);
        assertEquals(Math.round(normal * 1.5), larger.getFont().getSize());
        panel.setScale(1);
    }
}
