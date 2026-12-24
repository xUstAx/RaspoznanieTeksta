package formulagen;

import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// лента и оформление окна (без экрана): каждый пункт ленты и палитр создаёт
// блок, который проходит полный круг; щелчок по плитке добавляет основной вид
// группы; рисунки не пустые; каждый пресет применяется и доходит до интерфейса
class RibbonTest {

    // все пункты ленты и обеих палитр символов
    static List<Block.Template> everyTemplate() {
        List<Block.Template> all = new ArrayList<>(Block.TEMPLATES);
        all.addAll(Block.SYMBOLS_ON_RIBBON);
        all.addAll(Block.MORE_SYMBOLS);
        return all;
    }

    private static Ast.Row canon(Ast.Row formula) {
        return RoundTripTest.canon(formula);
    }

    private static Ast.Row ru(String text) {
        RuEngine engine = new RuEngine();
        engine.setUseNn(false);
        return engine.parse(text);
    }

    @Test
    void в_палитре_ещё_значки_не_налезают_друг_на_друга() {
        Fx.run(() -> {
            try {
                var more = Ribbon.class.getDeclaredMethod("moreSymbols");
                more.setAccessible(true);
                javafx.stage.Popup popup = (javafx.stage.Popup) more.invoke(new Ribbon());
                javafx.scene.Parent panel = (javafx.scene.Parent) popup.getContent().get(0);
                popup.getContent().remove(panel); // панель уже в сцене своего всплывающего окна — отвязываем
                Fx.fit(panel);
                List<Node> buttons = Fx.all(panel, n -> n instanceof Button b && b.getStyleClass().contains("symbol"));
                assertTrue(buttons.size() > 40, "значков в палитре «Ещё»: " + buttons.size());
                // длинные имена функций шире клетки — рамка раздвигается, а не режет и не налезает
                assertTrue(buttons.stream().anyMatch(n -> n.getLayoutBounds().getWidth() > 30),
                        "все значки одинаковой ширины — длинные имена функций обрезаны?");
                for (int i = 0; i < buttons.size(); i++) {
                    for (int j = i + 1; j < buttons.size(); j++) {
                        Bounds a = Fx.at(buttons.get(i));
                        Bounds b = Fx.at(buttons.get(j));
                        assertFalse(a.intersects(b), "значки №" + i + " и №" + j + " палитры «Ещё» налезают друг на друга");
                    }
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void каждый_пункт_ленты_даёт_блок_который_проходит_круг() {
        Fx.run(() -> {
            List<String> broken = new ArrayList<>();
            for (Block.Template t : everyTemplate()) {
                try {
                    BlockPanel panel = new BlockPanel();
                    panel.insert(t);
                    Ast.Row built = canon(panel.formula());
                    String syntax = SynGen.toSyntax(panel.formula());
                    String russian = RuGen.toRussian(panel.formula());
                    if (!built.equals(canon(Parser.parse(syntax)))) {
                        broken.add(t.label() + " → «" + syntax + "»");
                    }
                    if (!built.equals(canon(ru(russian)))) {
                        broken.add(t.label() + " → «" + russian + "»");
                    }
                } catch (RuntimeException e) {
                    broken.add(t.label() + ": " + e.getMessage());
                }
            }
            assertEquals(List.of(), broken);
        });
    }

    @Test
    void щелчок_по_плитке_добавляет_основной_вид_группы() {
        Fx.run(() -> {
            Ribbon ribbon = new Ribbon();
            List<Block.Template> chosen = new ArrayList<>();
            ribbon.onInsert(chosen::add);
            assertEquals(List.of("Дробь", "Индекс", "Корень", "Интеграл", "Крупный оператор", "Скобка", "Функция",
                    "Диакритические знаки", "Предел и логарифм", "Оператор", "Матрица"), ribbon.tileGroups());
            ribbon.tile("Интеграл").doClick();
            ribbon.tile("Матрица").doClick();
            ribbon.tile("Дробь").doClick();
            assertEquals(List.of("\u222B", "pmatrix 2x2", ""),
                    chosen.stream().map(Block.Template::variant).toList());
            for (String group : ribbon.tileGroups()) {
                assertTrue(ribbon.tile(group).hasMenu(), group + ": у плитки должен быть список видов группы");
            }
            assertFalse(ribbon.tile("Дробь").caption().isBlank());
        });
    }

    @Test
    void рисунки_ленты_и_кнопок_не_пустые() {
        Fx.run(() -> {
            List<String> blank = new ArrayList<>();
            for (Block.Template t : everyTemplate()) {
                if (Icons.tex(t.icon(), 13f).ink() < 0.015) blank.add(t.label());
            }
            assertEquals(List.of(), blank, "пустые рисунки");
            assertTrue(Icons.gear(16).ink() > 0.1, "шестерёнка");
            assertTrue(Icons.paste().ink() > 0.1, "Вставить в Word");
            assertTrue(Icons.openWord().ink() > 0.1, "Открыть в Word");
            assertTrue(Icons.copyText().ink() > 0.1, "Копировать как текст");
            assertTrue(Icons.picture().ink() > 0.1, "Сохранить PNG");
            assertTrue(Icons.copyPicture().ink() > 0.1, "Копировать рисунок");
            assertTrue(Icons.mathcad().ink() > 0.1, "В Mathcad");
        });
    }

    @Test
    void каждый_пресет_применяется_и_доходит_до_интерфейса() {
        Theme.Preset before = Theme.current();
        try {
            Fx.run(() -> {
                Main main = new Main(false);
                List<String> broken = new ArrayList<>();
                for (Theme.Preset preset : Theme.PRESETS) {
                    Theme.apply(preset, false);
                    String style = main.root.getStyle();
                    if (!style.contains("-accent: " + Theme.web(preset.accent()))) {
                        broken.add(preset.name() + ": акцентный цвет не дошёл — " + style);
                    }
                    if (Theme.dark() != preset.dark() || !Theme.current().equals(preset)) {
                        broken.add(preset.name() + ": тема не применилась");
                    }
                    Fx.place(main.scene);
                    // и кнопка перекрасилась: у светлых пресетов белая, у тёмных серая
                    String button = String.valueOf(main.undoBtn.getBackground().getFills().get(0).getFill());
                    if (!button.equals(preset.dark() ? "0x4e5052ff" : "0xffffffff")) {
                        broken.add(preset.name() + ": кнопка " + button);
                    }
                }
                assertEquals(List.of(), broken);
                // светлые и тёмные пресеты отличаются и цветами панелей
                Theme.apply(lightPreset(), false);
                java.awt.Color lightPaper = Theme.paper();
                Theme.apply(darkPreset(), false);
                assertTrue(!lightPaper.equals(Theme.paper()), "у тёмной темы другая бумага предпросмотра");
            });
        } finally {
            Fx.run(() -> Theme.apply(before, false));
        }
    }

    @Test
    void всплывающие_окна_встают_у_своего_узла_а_не_в_углу_экрана() {
        Fx.run(() -> {
            // у popup.show координаты экранные: узел на экране в (76, 835), окно высотой 89
            Bounds gear = new javafx.geometry.BoundingBox(76, 835, 22, 22);
            assertEquals(new Point2D(76, 744), Ribbon.anchorFor(gear, 89, false), "палитра пресетов — над шестерёнкой");
            assertEquals(new Point2D(76, 856), Ribbon.anchorFor(gear, 150, true), "список видов — под плиткой");
            // и положение узла на экране считается от окна, а не нулевое
            Main main = new Main(false);
            javafx.stage.Stage stage = new javafx.stage.Stage();
            stage.setScene(main.scene);
            stage.setX(100);
            stage.setY(50);
            Fx.place(main.scene);
            Bounds onScreen = main.gear.localToScreen(main.gear.getBoundsInLocal());
            assertEquals(100 + Fx.at(main.gear).getMinX(), onScreen.getMinX(), 0.5, "шестерёнка на экране: x");
            assertEquals(50 + Fx.at(main.gear).getMinY(), onScreen.getMinY(), 0.5, "шестерёнка на экране: y");
        });
    }

    private static Theme.Preset lightPreset() {
        return Theme.PRESETS.stream().filter(p -> !p.dark()).findFirst().orElseThrow();
    }

    private static Theme.Preset darkPreset() {
        return Theme.PRESETS.stream().filter(Theme.Preset::dark).findFirst().orElseThrow();
    }
}
