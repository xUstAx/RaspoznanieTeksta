package formulagen;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// новые блоки на панели (без экрана): матрица с клетками-полями, функция с
// именем, основанием и аргументом, индекс без основания, масштаб блоков
class NewBlocksTest {

    // первая конструкция формулы (не текстовое поле)
    private static Block construct(BlockPanel panel) {
        return panel.root().items.stream().filter(b -> b.kind != Block.Kind.TEXT).findFirst().orElseThrow();
    }

    // поля ввода под узлом в порядке следования
    private static List<Node> fields(Node root) {
        return Fx.all(root, n -> n instanceof TextField);
    }

    // тексты этих полей
    private static List<String> texts(List<Node> nodes) {
        return nodes.stream().map(n -> ((TextField) n).getText()).toList();
    }

    private static List<String> textsOf(Node root) {
        return texts(fields(root));
    }

    private static BlockPanel onScreen(String syntax) {
        BlockPanel panel = new BlockPanel();
        panel.showFormula(Parser.parse(syntax));
        Fx.scene(panel, 700, 600);
        return panel;
    }

    @Test
    void матрица_из_ленты_показывается_клетками_и_переживает_перестройку() {
        Fx.run(() -> {
            BlockPanel panel = new BlockPanel();
            panel.insert(Block.template("Матрица 2×2"));
            Block matrix = construct(panel);
            assertEquals(Block.Kind.MATRIX, matrix.kind);
            assertEquals(4, matrix.slots.size(), "у матрицы 2×2 четыре клетки");
            assertEquals("pmatrix{, ; , }", SynGen.toSyntax(panel.formula()));
            assertEquals(List.of("", "", "", ""), textsOf(panel.frame(matrix)));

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
        });
    }

    @Test
    void блок_перетаскивается_в_клетку_матрицы() {
        Fx.run(() -> {
            BlockPanel panel = onScreen("frac{a}{b} + pmatrix{, ; , }");
            List<Block> blocks = panel.root().items.stream().filter(b -> b.kind != Block.Kind.TEXT).toList();
            Block fraction = blocks.get(0);
            Block matrix = blocks.get(1);
            Rectangle2D cell = panel.bounds(fields(panel.frame(matrix)).get(2)); // третья клетка
            panel.dragTo(fraction, new Point2D(cell.getMinX() + cell.getWidth() / 2, cell.getMinY() + cell.getHeight() / 2));
            assertEquals(RoundTripTest.canon(Parser.parse("+ pmatrix{, ; frac{a}{b}, }")),
                    RoundTripTest.canon(panel.formula()));
        });
    }

    @Test
    void функция_из_ленты_имеет_поля_имени_основания_и_аргумента() {
        Fx.run(() -> {
            BlockPanel panel = new BlockPanel();
            panel.insert(Block.template("Логарифм с основанием"));
            Block function = construct(panel);
            assertEquals(Block.Kind.FUNCTION, function.kind);
            assertEquals(List.of("log", "2", ""), textsOf(panel.frame(function)));
            assertEquals("log_{2} ()", SynGen.toSyntax(panel.formula()));
            panel.insert(Block.template("Синус")); // курсор стоял в аргументе
            assertEquals("log_{2} (sin())", SynGen.toSyntax(panel.formula()));
            panel.showFormula(Parser.parse("log_{a+b}(sin(x) + 1)"));
            assertEquals("log_{a + b} (sin(x) + 1)", SynGen.toSyntax(panel.formula()));
            assertEquals(List.of("log", "a + b"), textsOf(panel.frame(construct(panel))).subList(0, 2));

            // блок, добавленный когда курсор в имени функции или её основании, идёт в аргумент
            BlockPanel other = new BlockPanel();
            other.insert(Block.template("Синус"));
            List<String> all = new ArrayList<>();
            for (Node item : other.canvasItems()) all.addAll(textsOf(item));
            assertEquals(List.of("", "sin", "", "", ""), all);
            other.focusField(2); // основание — простое поле, туда блоки не кладутся
            other.insert(Block.template("Дробь"));
            assertEquals("sin(frac{}{})", SynGen.toSyntax(other.formula()));
        });
    }

    @Test
    void неизвестное_имя_функции_сообщает_об_ошибке() {
        Fx.run(() -> {
            BlockPanel panel = new BlockPanel();
            panel.insert(Block.template("Синус"));
            construct(panel).slots.get(0).items.get(0).text = "фу";
            FormulaException error = assertThrows(FormulaException.class, panel::formula);
            assertTrue(error.getMessage().contains("Неизвестная функция"), error.getMessage());
        });
    }

    @Test
    void индекс_без_основания_не_ломает_формулу() {
        Fx.run(() -> {
            BlockPanel panel = new BlockPanel();
            panel.insert(Block.template("Нижний индекс"));
            assertEquals(RoundTripTest.canon(Parser.parse("()_{}")), RoundTripTest.canon(panel.formula()));
            panel.showFormula(Parser.parse("()_{i}"));
            Block index = construct(panel);
            assertEquals(Block.Kind.INDEX, index.kind);
            assertEquals("", index.slots.get(0).items.get(0).text, "пустое основание остаётся пустым полем");
        });
    }

    @Test
    void масштаб_увеличивает_поля_блоков() {
        Fx.run(() -> {
            BlockPanel panel = new BlockPanel();
            panel.showFormula(Parser.parse("frac{a}{b}"));
            double normal = panel.fieldNodes().get(0).getFont().getSize();
            panel.setScale(1.5);
            assertEquals(normal * 1.5, panel.fieldNodes().get(0).getFont().getSize(), 1e-9);
            panel.setScale(1);
        });
    }

    @Test
    void производная_из_ленты_это_свой_блок() {
        Fx.run(() -> {
            BlockPanel panel = new BlockPanel();
            panel.insert(Block.template("Производная (штрих)"));
            Block deriv = construct(panel);
            assertEquals(Block.Kind.DERIV, deriv.kind);
            assertEquals("Производная", deriv.title());
            assertEquals("()^{prime}", SynGen.toSyntax(panel.formula())); // пустое основание — пустые скобки
            deriv.slots.get(0).items.get(0).text = "f(x)";
            assertEquals("(f (x))^{prime}", SynGen.toSyntax(panel.formula())); // несколько элементов — в скобках
            BlockPanel shown = onScreen(SynGen.toSyntax(panel.formula()));
            // скобки в поле после перестройки стали настоящим блоком скобок внутри производной
            assertEquals(List.of("", "f", "x", "", ""), textsOf(shown.frame(construct(shown))));

            panel.showFormula(Parser.parse("sin''(x) + x^2'"));
            List<Block.Kind> kinds = panel.root().items.stream()
                    .filter(b -> b.kind != Block.Kind.TEXT).map(b -> b.kind).toList();
            assertEquals(List.of(Block.Kind.DERIV, Block.Kind.BRACKETS, Block.Kind.DERIV), kinds);
            assertEquals("Вторая производная", panel.root().items.get(1).title());
            assertEquals("sin^{prime prime} (x) + (x^{2})^{prime}", SynGen.toSyntax(panel.formula()));
        });
    }

    @Test
    void система_уравнений_и_совокупность_из_ленты() {
        Fx.run(() -> {
            BlockPanel panel = new BlockPanel();
            panel.insert(Block.template("Система уравнений"));
            Block system = construct(panel);
            assertEquals(Block.Kind.CASES, system.kind);
            assertEquals("Система 2×1", system.title());
            assertEquals(2, system.slots.size(), "у системы из двух уравнений две строки");
            assertEquals(List.of("", ""), textsOf(panel.frame(system)));
            assertEquals("cases{; }", SynGen.toSyntax(panel.formula()));

            system.slots.get(0).items.get(0).text = "x + y = 3";
            system.slots.get(1).items.get(0).text = "x - y = 1";
            String syntax = SynGen.toSyntax(panel.formula());
            assertEquals("cases{x + y = 3; x - y = 1}", syntax);
            panel.showFormula(Parser.parse(syntax)); // перестройка по тексту
            Block again = construct(panel);
            assertEquals(Block.Kind.CASES, again.kind);
            assertEquals(syntax, SynGen.toSyntax(panel.formula()));
            assertEquals(List.of("x + y = 3", "x - y = 1"), textsOf(panel.frame(again)));

            panel = new BlockPanel();
            panel.insert(Block.template("Совокупность"));
            Block union = construct(panel);
            assertEquals(Block.Kind.CASES, union.kind);
            assertEquals("Совокупность 2×1", union.title());
            assertEquals("bcases{; }", SynGen.toSyntax(panel.formula()));

            panel = new BlockPanel();
            panel.insert(Block.template("Система из трёх уравнений"));
            Block three = construct(panel);
            assertEquals(3, three.slots.size(), "три строки");
            assertEquals(Block.Kind.CASES, three.kind);
        });
    }
}
