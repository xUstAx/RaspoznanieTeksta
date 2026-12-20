package formulagen;

import org.junit.jupiter.api.Test;

import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Раскладка окна (без экрана) такая, как её попросил пользователь: лента
 * блоков над «Формулой из блоков» и начинается от её края, кнопки для Word над
 * «Готовой формулой», внизу слева квадратная шестерёнка и остальные кнопки,
 * справа ползунок масштаба. И масштаб колесом: с Ctrl не прокручивает.
 */
class WindowLayoutTest {

    private static <T> T field(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(owner);
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component c : container.getComponents()) {
            if (c instanceof Container inner) layout(inner);
        }
    }

    /** Положение компонента в координатах окна. */
    private static Point at(Main main, Component component) {
        return SwingUtilities.convertPoint(component, 0, 0, main);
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

    @Test
    void раскладка_окна_как_просил_пользователь() throws Exception {
        Theme.Preset before = Theme.current();
        Main main = new Main(false);
        try {
            layout(main);
            JComponent ribbon = field(main, "ribbon");
            JComponent blocks = field(main, "blocks");
            JComponent wordBar = field(main, "wordBar");
            JComponent preview = field(main, "preview");
            JComponent gear = field(main, "gear");
            JComponent undo = field(main, "undoBtn");
            JComponent slider = field(main, "zoomSlider");
            JComponent status = field(main, "status");
            int right = main.getContentPane().getWidth();

            Point ribbonAt = at(main, ribbon);
            Point blocksAt = at(main, blocks);
            assertEquals(blocksAt.x, ribbonAt.x, "лента должна начинаться от начала панели блоков");
            assertTrue(ribbonAt.y < blocksAt.y, "лента должна стоять над панелью блоков");

            Point wordAt = at(main, wordBar);
            Point previewAt = at(main, preview);
            assertTrue(wordAt.y < previewAt.y, "кнопки для Word должны стоять над готовой формулой");
            assertTrue(wordAt.x < previewAt.x + preview.getWidth(), "кнопки для Word — над готовой формулой");

            Point gearAt = at(main, gear);
            assertTrue(gearAt.x < at(main, undo).x, "шестерёнка — левее остальных кнопок");
            assertEquals(gear.getWidth(), gear.getHeight(), "шестерёнка — квадратная");
            assertTrue(gear.getWidth() <= 30, "шестерёнка — небольшая квадратная кнопка: " + gear.getWidth());

            JComponent zoomLabel = field(main, "zoomLabel");
            int zoomRight = at(main, zoomLabel).x + zoomLabel.getWidth(); // ползунок и проценты — одна группа
            assertTrue(right - zoomRight < 40, "ползунок масштаба должен быть в правом нижнем углу: "
                    + zoomRight + " из " + right);
            assertTrue(at(main, slider).y <= gearAt.y + gear.getHeight(), "ползунок — на линии нижних кнопок");
            assertTrue(at(main, status).y > gearAt.y, "строка состояния — под кнопками");

            // в ленте две группы, как на вкладке «Уравнение» в Word
            Ribbon bar = (Ribbon) ribbon;
            assertTrue(bar.getComponentCount() >= 2);
        } finally {
            main.dispose();
            Theme.apply(before, false);
        }
    }

    @Test
    void ctrl_колесо_над_блоками_масштабирует_а_не_прокручивает() throws Exception {
        Theme.Preset preset = Theme.current();
        double zoom = Theme.zoom();
        Main main = new Main(false);
        try {
            BlockPanel blocks = field(main, "blocks");
            blocks.showFormula(Parser.parse(String.join(" + ", Collections.nCopies(60, "frac{a+b}{c}"))));
            blocks.setSize(320, 120);
            // полосы прокрутки включаются не с первого прохода: каждая меняет место под представление
            for (int pass = 0; pass < 3; pass++) layout(blocks);
            // Без экрана событие не перенаправляется к предку само — шлём его панели просмотра,
            // как это делает JDK для колесика над полем внутри прокручиваемой панели
            Component viewport = blocks.getViewport();
            JScrollBar bar = blocks.getVerticalScrollBar();
            assertTrue(bar.getMaximum() - bar.getVisibleAmount() > 0, "панель должна уметь прокручиваться");

            MouseWheelEvent plain = wheel(viewport, 0, 1);
            viewport.dispatchEvent(plain);
            assertTrue(bar.getValue() > 0, "без Ctrl колесо должно прокручивать панель");

            bar.setValue(0);
            double before = Theme.zoom();
            MouseWheelEvent withCtrl = wheel(viewport, MouseEvent.CTRL_DOWN_MASK, -1);
            viewport.dispatchEvent(withCtrl);
            assertTrue(withCtrl.isConsumed(), "с Ctrl событие поглощается");
            assertEquals(0, bar.getValue(), "с Ctrl панель прокручиваться не должна");
            assertEquals(before + 0.1, Theme.zoom(), 1e-9, "с Ctrl колесо вверх приближает");
            assertEquals(Math.round((before + 0.1) * 100), ((javax.swing.JSlider) field(main, "zoomSlider")).getValue());
        } finally {
            main.setZoom(zoom, true); // вернуть сохранённый масштаб
            main.dispose();
            Theme.apply(preset, false);
        }
    }

    private static MouseWheelEvent wheel(Component source, int modifiers, int rotation) {
        return new MouseWheelEvent(source, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(),
                modifiers, 10, 10, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rotation);
    }

    @Test
    void при_первом_запуске_все_элементы_получают_вид_выбранной_темы() throws Exception {
        Theme.Preset preset = Theme.current();
        // до создания окна программы вид ещё стандартный, как при запуске приложения
        javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getCrossPlatformLookAndFeelClassName());
        Main main = new Main(false);
        try {
            JComponent undo = field(main, "undoBtn");
            BlockPanel blocks = field(main, "blocks");
            JComponent slider = field(main, "zoomSlider");
            for (JComponent c : new JComponent[]{undo, blocks.getVerticalScrollBar(), slider}) {
                assertTrue(c.getUI().getClass().getName().startsWith("com.formdev.flatlaf."),
                        "элемент должен получить вид темы, а не стандартный: " + c.getUI().getClass().getName());
            }
        } finally {
            main.dispose();
            Theme.apply(preset, false);
        }
    }

    @Test
    void лента_переносится_на_вторую_строку_в_узкой_панели_и_растёт_по_высоте() throws Exception {
        Main main = new Main(false);
        try {
            layout(main);
            JComponent ribbon = field(main, "ribbon");
            JComponent blocks = field(main, "blocks");
            int wide = ribbon.getHeight();
            // сужаем правую колонку: группы ленты не помещаются в одну строку.
            // На экране после первой раскладки лента сама просит пересобрать её (revalidate) — здесь второй проход вручную
            Container column = ribbon.getParent().getParent();
            column.setSize(column.getWidth() / 2, column.getHeight());
            layout(column);
            layout(column);
            assertTrue(ribbon.getHeight() > wide, "в узкой панели лента выше: " + ribbon.getHeight() + " из " + wide);
            // последняя плитка целиком внутри ленты, а не обрезана
            Component last = null;
            for (Component c : ribbon.getComponents()) last = c;
            assertNotNull(last);
            assertTrue(last.getY() + last.getHeight() <= ribbon.getHeight(), "вторая строка ленты обрезана");
            assertNotNull(blocks);
        } finally {
            main.dispose();
        }
    }
}
