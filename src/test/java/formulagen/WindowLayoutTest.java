package formulagen;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.VBox;
import javafx.scene.input.ScrollEvent;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// раскладка окна (без экрана) такая, как её попросил пользователь: лента
// блоков над «Формулой из блоков» и начинается от её края, кнопки для Word над
// «Готовой формулой», внизу слева квадратная шестерёнка и остальные кнопки,
// справа ползунок масштаба. И масштаб колесом: с Ctrl не прокручивает
class WindowLayoutTest {

    private static Bounds bounds(Node node) {
        return Fx.at(node);
    }

    @Test
    void раскладка_окна_как_просил_пользователь() {
        Theme.Preset before = Theme.current();
        try {
            Fx.run(() -> {
                Main main = new Main(false);
                Fx.place(main.scene);
                double right = main.root.getWidth();
                Bounds ribbon = bounds(main.ribbon);
                Bounds blocks = bounds(main.blocks);
                assertEquals(ribbon.getMinX(), blocks.getMinX(), 1, "лента должна начинаться от начала панели блоков");
                assertTrue(ribbon.getMinY() < blocks.getMinY(), "лента должна стоять над панелью блоков");

                Bounds word = bounds(main.wordBar);
                Bounds preview = bounds(main.preview);
                assertTrue(word.getMaxY() <= preview.getMinY(), "кнопки для Word должны стоять над готовой формулой");
                assertTrue(word.getMinX() < preview.getMaxX(), "кнопки для Word — над готовой формулой");

                Bounds gear = bounds(main.gear);
                assertTrue(gear.getMinX() < bounds(main.undoBtn).getMinX(), "шестерёнка — левее остальных кнопок");
                assertEquals(gear.getWidth(), gear.getHeight(), 1, "шестерёнка — квадратная");
                assertTrue(gear.getWidth() <= 30, "шестерёнка — небольшая квадратная кнопка: " + gear.getWidth());

                Bounds zoomLabel = bounds(main.zoomLabel);
                assertTrue(right - zoomLabel.getMaxX() < 40,
                        "ползунок масштаба должен быть в правом нижнем углу: " + zoomLabel.getMaxX() + " из " + right);
                assertTrue(bounds(main.zoomSlider).getMinY() <= gear.getMaxY(), "ползунок — на линии нижних кнопок");
                assertTrue(bounds(main.status).getMinY() > gear.getMinY(), "строка состояния — под кнопками");
                assertTrue(bounds(main.status).getMaxY() <= main.root.getHeight(), "строка состояния внутри окна");

                // в ленте две группы, как на вкладке «Уравнение» в Word
                assertTrue(main.ribbon.getChildren().size() >= 2);
            });
        } finally {
            Fx.run(() -> Theme.apply(before, false));
        }
    }

    @Test
    void ctrl_колесо_над_блоками_масштабирует_а_не_прокручивает() {
        Theme.Preset preset = Theme.current();
        double zoom = Theme.zoom();
        try {
            Fx.run(() -> {
                Main main = new Main(false);
                main.blocks.showFormula(Parser.parse(String.join(" + ", Collections.nCopies(60, "frac{a+b}{c}"))));
                Fx.place(main.scene);

                double before = Theme.zoom();
                ScrollEvent withCtrl = wheel(main.blocks, true);
                main.blocks.fireEvent(withCtrl);
                assertTrue(withCtrl.isConsumed(), "с Ctrl событие гасится");
                assertEquals(before + 0.1, Theme.zoom(), 1e-9, "с Ctrl колесо вверх приближает");
                assertEquals(Math.round((before + 0.1) * 100), ((int) main.zoomSlider.getValue()));

                main.blocks.fireEvent(wheel(main.blocks, false));
                assertEquals(before + 0.1, Theme.zoom(), 1e-9, "без Ctrl масштаб не трогается");
            });
        } finally {
            Fx.run(() -> Theme.setZoom(zoom, true)); // вернуть сохранённый масштаб
            Fx.run(() -> Theme.apply(preset, false));
        }
    }

    @Test
    void при_первом_запуске_все_элементы_получают_вид_выбранной_темы() {
        Theme.Preset preset = Theme.current();
        try {
            Fx.run(() -> {
                Theme.apply(Theme.DEFAULT, false); // светлый пресет
                Main main = new Main(false);
                Fx.place(main.scene);
                String light = String.valueOf(main.undoBtn.getBackground().getFills().get(0).getFill());
                String frame = String.valueOf(main.blocks.getBorder().getStrokes().get(0).getLeftStroke());
                assertEquals("0xffffffff", light, "кнопка светлой темы");
                assertEquals("0xc2c2c2ff", frame, "рамка панели — цвет границы FlatLaf");

                Theme.apply(Theme.PRESETS.get(5), false); // «Тёмный»
                Fx.place(main.scene);
                assertEquals("0x4e5052ff", String.valueOf(main.undoBtn.getBackground().getFills().get(0).getFill()),
                        "после смены пресета кнопка перекрасилась");
            });
        } finally {
            Fx.run(() -> Theme.apply(preset, false));
        }
    }

    @Test
    void лента_переносится_на_вторую_строку_в_узкой_панели_и_растёт_по_высоте() {
        Fx.run(() -> {
            Ribbon wide = new Ribbon();
            Fx.scene(new VBox(wide), 900, 400); // в VBox лента получает ширину панели и свою высоту — как в окне
            double oneRow = wide.getHeight();
            assertTrue(oneRow > 60 && oneRow < 110, "в широкой панели лента в одну строку: " + oneRow);

            // сужаем: группы ленты не помещаются в одну строку
            Ribbon narrow = new Ribbon();
            Fx.scene(new VBox(narrow), 450, 400);
            assertTrue(narrow.getHeight() > oneRow, "в узкой панели лента выше: " + narrow.getHeight() + " из " + oneRow);
            // последняя плитка целиком внутри ленты, а не обрезана
            List<Node> children = narrow.getChildren();
            Node last = children.get(children.size() - 1);
            assertNotNull(last);
            assertTrue(last.getLayoutY() + last.getLayoutBounds().getHeight() <= narrow.getHeight(), "вторая строка ленты обрезана");
        });
    }

    @Test
    void кнопки_масштаба_показывают_минус_и_плюс() {
        Fx.run(() -> {
            Main main = new Main(false);
            Fx.place(main.scene);
            List<Button> small = Fx.all(main.root, n -> n instanceof Button b && b.getStyleClass().contains("small"))
                    .stream().map(n -> (Button) n).toList();
            assertEquals(List.of("−", "+"), small.stream().map(Button::getText).toList());
            for (Button button : small) {
                Node text = button.lookup(".text");
                assertNotNull(text, "у кнопки «" + button.getText() + "» нет своего текста");
                // знаку должно хватать места внутри кнопки: иначе JavaFX молча обрезает его целиком
                assertTrue(text.getLayoutBounds().getWidth() <= button.getWidth() - 4,
                        "знак «" + button.getText() + "» шире кнопки: " + text.getLayoutBounds().getWidth()
                                + " из " + button.getWidth());
                assertTrue(text.getLayoutBounds().getHeight() <= button.getHeight() - 4,
                        "знак «" + button.getText() + "» выше кнопки: " + text.getLayoutBounds().getHeight()
                                + " из " + button.getHeight());
            }
        });
    }

    @Test
    void дорожка_ползунка_закрашена_акцентом_до_бегунка() {
        double zoom = Theme.zoom();
        try {
            Fx.run(() -> {
                Main main = new Main(false);
                Fx.place(main.scene);
                main.setZoom(1.0, false);
                assertTrue(main.trackStyle().contains("-slider-thumb 0%, -slider-thumb 33%, -slider-track 33%, -slider-track 100%"),
                        main.trackStyle());
                main.setZoom(2.0, false);
                assertTrue(main.trackStyle().contains("-slider-thumb 0%, -slider-thumb 100%"), main.trackStyle());
            });
        } finally {
            Fx.run(() -> Theme.setZoom(zoom, true)); // вернуть сохранённый масштаб
        }
    }

    @Test
    void пресеты_с_разным_акцентом_дают_разные_цвета_фокуса_и_ползунка() {
        Theme.Preset before = Theme.current();
        try {
            Fx.run(() -> {
                Theme.apply(Theme.PRESETS.get(0), false); // «Голубой»
                String blue = Theme.style();
                Theme.apply(Theme.PRESETS.get(2), false); // «Оранжевый»
                String orange = Theme.style();
                assertFalse(blue.equals(orange), "стили пресетов совпадают");
                for (String name : List.of("-focus", "-slider-thumb", "-active")) {
                    assertEquals("#3574f0", lookedUp(blue, name), name + " в «Голубом»");
                    assertEquals("#e07a1f", lookedUp(orange, name), name + " в «Оранжевом»");
                }
                // рамка описания берёт цвет из темы: с курсором — акцент, без — цвет границы
                Main main = new Main(false);
                Fx.place(main.scene);
                assertTrue(main.inputScroll.getStyle().contains("-fx-border-color: -border;"), main.inputScroll.getStyle());
            });
        } finally {
            Fx.run(() -> Theme.apply(before, false));
        }
    }

    // значение именованного цвета в строке стиля: « -focus: #3574f0;» → #3574f0
    private static String lookedUp(String style, String name) {
        for (String part : style.split(";")) {
            String p = part.trim().toLowerCase(java.util.Locale.ROOT);
            if (p.startsWith(name + ": ")) return p.substring(name.length() + 2);
        }
        return "";
    }

    private static ScrollEvent wheel(Node node, boolean ctrl) {
        return new ScrollEvent(node, node, ScrollEvent.SCROLL, 10, 10, 10, 10, false, ctrl, false, false, false, false,
                0, 40, 0, 40, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, null);
    }
}
