package formulagen;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.input.ScrollEvent;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// сквозная проверка окна (без экрана): текст описания, готовая формула и
// блоки идут в ногу — в какую бы сторону ни правил пользователь
class MainTest {

    private static final String START = "корень третьей степени из x-b в квадрате, это разделить на x-2";
    private static final String START_SYNTAX = "frac{root{3}{(x-b)^2}}{x-2}";

    private static Ast.Row canon(String syntax) {
        return RoundTripTest.canon(Parser.parse(syntax));
    }

    private static String status(Main main) {
        return main.status.getText();
    }

    // ожидание отложенного разбора текста (400 мс) — поток JavaFX в это время свободен
    private static void settle() throws InterruptedException {
        Thread.sleep(900);
    }

    @Test
    void при_старте_текст_разобран_и_показан_блоками() {
        Fx.run(() -> {
            Main main = new Main(false);
            assertEquals(START, main.input.getText());
            assertEquals(canon(START_SYNTAX), RoundTripTest.canon(main.blocks.formula()));
            assertEquals("Разобрано.", status(main));
            assertEquals(11, Block.GROUPS.size(), "группы структур на ленте — как в Word");
        });
    }

    @Test
    void правка_блока_переписывает_русское_описание() {
        Fx.run(() -> {
            Main main = new Main(false);
            BlockPanel blocks = main.blocks;
            blocks.insert(Block.TEMPLATES.get(0)); // «Дробь» с ленты

            String text = main.input.getText();
            assertNotEquals(START, text, "описание не переписалось");
            assertTrue(text.contains("дробь числитель корень степени три из"), text); // прежняя формула — словами
            assertTrue(text.endsWith("дробь числитель знаменатель"), text); // и новый пустой блок
            assertEquals("Разобрано.", status(main));
            // новое описание снова разбирается ровно в то, что показывают блоки
            RuEngine engine = new RuEngine();
            engine.setUseNn(false);
            assertEquals(RoundTripTest.canon(blocks.formula()), RoundTripTest.canon(engine.parse(text)));
        });
    }

    @Test
    void набор_текста_перестраивает_блоки_и_не_переписывает_текст() throws Exception {
        Main main = Fx.get(() -> new Main(false));
        Fx.run(() -> main.input.setText("икс в квадрате плюс один"));
        settle();
        Fx.run(() -> {
            assertEquals("икс в квадрате плюс один", main.input.getText()); // слова пользователя сохраняются
            assertEquals(canon("x^2 + 1"), RoundTripTest.canon(main.blocks.formula()));
            assertEquals("Разобрано.", status(main));
        });
    }

    @Test
    void неразобранное_описание_оставляет_блоки_на_месте() throws Exception {
        Main main = Fx.get(() -> new Main(false));
        Fx.run(() -> main.input.setText("дробь икс"));
        settle();
        Fx.run(() -> {
            assertTrue(status(main).startsWith("Не разобрано:"), status(main));
            assertEquals(canon(START_SYNTAX), RoundTripTest.canon(main.blocks.formula()));
            assertNull(main.formulaOrNull(), "неразобранная формула не должна уходить в Word");
        });
    }

    @Test
    void незнакомое_слово_не_теряется_молча() throws Exception {
        Main main = Fx.get(() -> new Main(false));
        Fx.run(() -> main.input.setText("корень кубический из икс"));
        settle();
        Fx.run(() -> {
            assertEquals(canon("sqrt{x}"), RoundTripTest.canon(main.blocks.formula())); // формула собрана из знакомых слов
            assertTrue(status(main).startsWith("Незнакомые слова пропущены: «кубический»"), status(main));
            assertEquals(Color.web("#965000"), main.status.getTextFill()); // предупреждение, а не тихое «Разобрано»

            main.input.setText("корень из икс");
        });
        settle();
        Fx.run(() -> assertEquals("Разобрано.", status(main)));
    }

    @Test
    void смена_режима_переводит_описание_и_сохраняет_формулу() {
        Fx.run(() -> {
            Main main = new Main(false);
            ComboBox<String> mode = main.mode;
            Ast.Row before = RoundTripTest.canon(main.blocks.formula());

            mode.getSelectionModel().select(0); // «Синтаксис»
            assertEquals("frac{root{3}{(x - b)^{2}}}{x - 2}", main.input.getText());
            assertEquals(before, RoundTripTest.canon(main.blocks.formula()), "формула не должна меняться от смены режима");
            assertEquals("Разобрано.", status(main));

            mode.getSelectionModel().select(1); // назад, в русский текст
            RuEngine engine = new RuEngine();
            engine.setUseNn(false);
            assertEquals(before, RoundTripTest.canon(engine.parse(main.input.getText())),
                    "переведённое описание должно давать ту же формулу");
            assertEquals(before, RoundTripTest.canon(main.blocks.formula()));

            // откат возвращает и текст, и режим
            main.undoBtn.fire();
            main.undoBtn.fire();
            assertEquals(START, main.input.getText());
            assertEquals(1, mode.getSelectionModel().getSelectedIndex());
            assertEquals(before, RoundTripTest.canon(main.blocks.formula()));
        });
    }

    @Test
    void русский_текст_в_режиме_синтаксиса_замечают() throws Exception {
        Main main = Fx.get(() -> new Main(false));
        Fx.run(() -> main.mode.getSelectionModel().select(0)); // описание перевелось в синтаксис — предупреждения нет
        Fx.run(() -> assertEquals("Разобрано.", status(main)));
        Fx.run(() -> main.input.setText("икс плюс один")); // русский текст набран, а режим остался «Синтаксис»
        settle();
        Fx.run(() -> assertTrue(status(main).startsWith("Похоже на русский текст"), status(main)));
    }

    @Test
    void откат_и_возврат_переключают_текст_и_блоки() {
        Fx.run(() -> {
            Main main = new Main(false);
            Button undo = main.undoBtn;
            Button redo = main.redoBtn;
            assertTrue(undo.isDisabled() && redo.isDisabled(), "в начале истории откатывать нечего");

            main.blocks.insert(Block.TEMPLATES.get(0));
            String changed = main.input.getText();
            assertTrue(!undo.isDisabled(), "после правки блока должен работать откат");

            undo.fire();
            assertEquals(START, main.input.getText());
            assertEquals(canon(START_SYNTAX), RoundTripTest.canon(main.blocks.formula()));
            assertTrue(!redo.isDisabled(), "после отката должен работать возврат");

            redo.fire();
            assertEquals(changed, main.input.getText());
            assertEquals(canon(START_SYNTAX + " frac{}{}"), RoundTripTest.canon(main.blocks.formula()));
        });
    }

    @Test
    void откат_набранного_текста() throws Exception {
        Main main = Fx.get(() -> new Main(false));
        Fx.run(() -> main.input.setText("икс плюс один"));
        settle();
        Fx.run(() -> {
            main.undoBtn.fire();
            assertEquals(START, main.input.getText());
        });
    }

    @Test
    void ctrl_колесо_меняет_масштаб_а_без_ctrl_крутит() {
        Theme.Preset preset = Theme.current();
        double was = Theme.zoom();
        try {
            Fx.run(() -> {
                Main main = new Main(false);
                // с Ctrl: событие гасится фильтром — масштаб меняется, до прокрутки не доходит
                ScrollEvent withCtrl = wheel(main.preview, true, 1);
                main.preview.fireEvent(withCtrl);
                assertTrue(withCtrl.isConsumed(), "с Ctrl событие должно гаситься (иначе докатится до прокрутки)");
                assertEquals(Math.min(2, Math.round(was * 10 + 1) / 10d), Theme.zoom(), 1e-9,
                        "колесо вверх должно увеличивать масштаб на 0,1");

                // без Ctrl: событие не гасится — докатывается до прокрутки, масштаб не трогается
                ScrollEvent plain = wheel(main.input, false, 1);
                main.input.fireEvent(plain);
                assertTrue(!plain.isConsumed(), "без Ctrl событие должно идти на прокрутку");
                assertEquals(Math.min(2, Math.round(was * 10 + 1) / 10d), Theme.zoom(), 1e-9,
                        "без Ctrl масштаб не должен меняться");
            });
        } finally {
            Fx.run(() -> Theme.setZoom(was, true)); // вернуть сохранённый масштаб
            Fx.run(() -> Theme.apply(preset, false));
        }
    }

    // событие колеса над узлом (без экрана): rotation > 0 — колесо вверх (у JavaFX знак не как в AWT)
    private static ScrollEvent wheel(Node node, boolean ctrl, double rotation) {
        // источник и цель — сам узел: иначе fireEvent отдаёт копию события, и «поглощено» будет у неё, а не у нашей
        return new ScrollEvent(node, node, ScrollEvent.SCROLL, 10, 10, 10, 10, false, ctrl, false, false, false, false,
                0, rotation, 0, rotation, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, null);
    }

    @Test
    void в_справке_есть_раздел_про_кнопку_обучить_сеть_и_новые_выражения() throws Exception {
        var field = Main.class.getDeclaredField("HELP");
        field.setAccessible(true);
        String help = (String) field.get(null);
        assertTrue(help.contains("НЕЙРОСЕТЬ И КНОПКА «ОБУЧИТЬ СЕТЬ»"), "в справке нет раздела про обучение сети");
        for (String what : List.of("«Обучить сеть»", "2 000", "15 раз", "models/nn-tagger.zip", "фоновом потоке",
                "В рисунок", "факториал", "Производная", "cases{", "система уравнений")) {
            assertTrue(help.contains(what), "в справке нет слов «" + what + "»");
        }
    }
}
