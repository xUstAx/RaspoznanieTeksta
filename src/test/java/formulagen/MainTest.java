package formulagen;

import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Сквозная проверка окна (без экрана): текст описания, готовая формула и
 * блоки идут в ногу — в какую бы сторону ни правил пользователь.
 */
class MainTest {

    private static final String START = "корень третьей степени из x-b в квадрате, это разделить на x-2";
    private static final String START_SYNTAX = "frac{root{3}{(x-b)^2}}{x-2}";

    private static <T> T field(Object owner, String name) throws Exception {
        java.lang.reflect.Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(owner);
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

    private static JButton button(Main main, String text) {
        JButton button = (JButton) find(main, c -> c instanceof JButton b && b.getText().equals(text));
        assertTrue(button != null, "в окне нет кнопки «" + text + "»");
        return button;
    }

    private static Ast.Row canon(String syntax) {
        return RoundTripTest.canon(Parser.parse(syntax));
    }

    private static String status(Main main) throws Exception {
        return ((JLabel) field(main, "status")).getText();
    }

    /** Ожидание отложенного разбора текста (таймер 400 мс). */
    private static void settle() throws InterruptedException {
        Thread.sleep(900);
    }

    @Test
    void при_старте_текст_разобран_и_показан_блоками() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        BlockPanel blocks = field(main, "blocks");
        assertEquals(START, input.getText());
        assertEquals(canon(START_SYNTAX), RoundTripTest.canon(blocks.formula()));
        assertEquals("Разобрано.", status(main));
        assertEquals(11, Block.GROUPS.size(), "группы структур на ленте — как в Word");
    }

    @Test
    void правка_блока_переписывает_русское_описание() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        BlockPanel blocks = field(main, "blocks");

        Block.Template fraction = Block.TEMPLATES.get(0); // «Дробь» из меню «Дроби и корни»
        blocks.insert(fraction);

        String text = input.getText();
        assertNotEquals(START, text, "описание не переписалось");
        assertTrue(text.contains("дробь числитель корень степени три из"), text); // прежняя формула — словами
        assertTrue(text.endsWith("дробь числитель знаменатель"), text); // и новый пустой блок
        assertEquals("Разобрано.", status(main));
        // новое описание снова разбирается ровно в то, что показывают блоки
        RuEngine engine = new RuEngine();
        engine.setUseNn(false);
        assertEquals(RoundTripTest.canon(blocks.formula()), RoundTripTest.canon(engine.parse(text)));
    }

    @Test
    void набор_текста_перестраивает_блоки_и_не_переписывает_текст() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        BlockPanel blocks = field(main, "blocks");

        input.setText("икс в квадрате плюс один");
        settle();
        assertEquals("икс в квадрате плюс один", input.getText()); // слова пользователя сохраняются
        assertEquals(canon("x^2 + 1"), RoundTripTest.canon(blocks.formula()));
        assertEquals("Разобрано.", status(main));
    }

    @Test
    void неразобранное_описание_оставляет_блоки_на_месте() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        BlockPanel blocks = field(main, "blocks");

        input.setText("дробь икс");
        settle();
        assertTrue(status(main).startsWith("Не разобрано:"), status(main));
        assertEquals(canon(START_SYNTAX), RoundTripTest.canon(blocks.formula()));
        assertNull(field(main, "formula"), "неразобранная формула не должна уходить в Word");
    }

    @Test
    void незнакомое_слово_не_теряется_молча() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        BlockPanel blocks = field(main, "blocks");
        JLabel status = field(main, "status");

        input.setText("корень кубический из икс");
        settle();
        assertEquals(canon("sqrt{x}"), RoundTripTest.canon(blocks.formula())); // формула собрана из знакомых слов
        assertTrue(status.getText().startsWith("Незнакомые слова пропущены: «кубический»"), status.getText());
        assertEquals(new Color(150, 80, 0), status.getForeground()); // предупреждение, а не тихое «Разобрано»

        input.setText("корень из икс");
        settle();
        assertEquals("Разобрано.", status.getText());
    }

    @Test
    void смена_режима_переводит_описание_и_сохраняет_формулу() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        BlockPanel blocks = field(main, "blocks");
        JComboBox<String> mode = field(main, "mode");
        Ast.Row before = RoundTripTest.canon(blocks.formula());

        mode.setSelectedIndex(0); // «Синтаксис»
        assertEquals("frac{root{3}{(x - b)^{2}}}{x - 2}", input.getText());
        assertEquals(before, RoundTripTest.canon(blocks.formula()), "формула не должна меняться от смены режима");
        assertEquals("Разобрано.", status(main));

        mode.setSelectedIndex(1); // назад, в русский текст
        RuEngine engine = new RuEngine();
        engine.setUseNn(false);
        assertEquals(before, RoundTripTest.canon(engine.parse(input.getText())),
                "переведённое описание должно давать ту же формулу");
        assertEquals(before, RoundTripTest.canon(blocks.formula()));

        // откат возвращает и текст, и режим
        button(main, "\u27F2 Отменить").doClick();
        button(main, "\u27F2 Отменить").doClick();
        assertEquals(START, input.getText());
        assertEquals(1, mode.getSelectedIndex());
        assertEquals(before, RoundTripTest.canon(blocks.formula()));
    }

    @Test
    void русский_текст_в_режиме_синтаксиса_замечают() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        JComboBox<String> mode = field(main, "mode");

        mode.setSelectedIndex(0); // описание перевелось в синтаксис — предупреждения нет
        assertEquals("Разобрано.", status(main));

        input.setText("икс плюс один"); // русский текст набран, а режим остался «Синтаксис»
        settle();
        assertTrue(status(main).startsWith("Похоже на русский текст"), status(main));
    }

    @Test
    void откат_и_возврат_переключают_текст_и_блоки() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        BlockPanel blocks = field(main, "blocks");
        JButton undo = button(main, "\u27F2 Отменить");
        JButton redo = button(main, "\u27F3 Вернуть");
        assertTrue(!undo.isEnabled() && !redo.isEnabled(), "в начале истории откатывать нечего");

        blocks.insert(Block.TEMPLATES.get(0));
        String changed = input.getText();
        assertTrue(undo.isEnabled(), "после правки блока должен работать откат");

        undo.doClick();
        assertEquals(START, input.getText());
        assertEquals(canon(START_SYNTAX), RoundTripTest.canon(blocks.formula()));
        assertTrue(redo.isEnabled(), "после отката должен работать возврат");

        redo.doClick();
        assertEquals(changed, input.getText());
        assertEquals(canon(START_SYNTAX + " frac{}{}"), RoundTripTest.canon(blocks.formula()));
    }

    @Test
    void откат_набранного_текста() throws Exception {
        Main main = new Main(false);
        JTextArea input = field(main, "input");
        JButton undo = button(main, "\u27F2 Отменить");

        input.setText("икс плюс один");
        settle();
        undo.doClick();
        assertEquals(START, input.getText());
    }

    @Test
    void ctrl_колесо_меняет_масштаб_а_без_ctrl_крутит() throws Exception {
        Main main = new Main(false);
        PreviewPanel preview = field(main, "preview");
        JTextArea input = field(main, "input");
        JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, input);
        assertTrue(scroll != null, "описание должно лежать в JScrollPane");
        double was = Theme.zoom();
        try {
            // с Ctrl: событие поглощается — масштаб меняется, панель не прокручивается
            MouseWheelEvent withCtrl = wheel(preview, MouseEvent.CTRL_DOWN_MASK, -1);
            preview.dispatchEvent(withCtrl);
            assertTrue(withCtrl.isConsumed(), "с Ctrl событие должно поглощаться (иначе докатится до прокрутки)");
            assertEquals(Math.min(2, Math.round(was * 10 + 1) / 10d), Theme.zoom(), 1e-9,
                    "колесо вверх должно увеличивать масштаб на 0,1");

            // без Ctrl: событие не поглощается — докатывается до JScrollPane, масштаб не трогается
            MouseWheelEvent plain = wheel(input, 0, -1);
            input.dispatchEvent(plain);
            assertTrue(!plain.isConsumed(), "без Ctrl событие должно идти на прокрутку");
            assertEquals(Math.min(2, Math.round(was * 10 + 1) / 10d), Theme.zoom(), 1e-9,
                    "без Ctrl масштаб не должен меняться");
        } finally {
            Theme.setZoom(was, true); // вернуть сохранённый масштаб
        }
    }

    /** Событие колеса над компонентом (без экрана). */
    private static MouseWheelEvent wheel(Component source, int modifiers, int rotation) {
        return new MouseWheelEvent(source, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(),
                modifiers, 10, 10, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, rotation);
    }
}
