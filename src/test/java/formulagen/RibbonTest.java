package formulagen;

import org.junit.jupiter.api.Test;

import javax.swing.UIManager;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Лента и оформление окна (без экрана): каждый пункт ленты и палитр создаёт
 * блок, который проходит полный круг; щелчок по плитке добавляет основной вид
 * группы; рисунки не пустые; каждый пресет применяется и доходит до интерфейса.
 */
class RibbonTest {

    /** Все пункты ленты и обеих палитр символов. */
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
    void каждый_пункт_ленты_даёт_блок_который_проходит_круг() {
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
    }

    @Test
    void щелчок_по_плитке_добавляет_основной_вид_группы() {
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
    }

    @Test
    void рисунки_ленты_и_кнопок_не_пустые() {
        List<String> blank = new ArrayList<>();
        for (Block.Template t : everyTemplate()) {
            if (Icons.tex(t.icon(), 13f).ink() < 0.015) blank.add(t.label());
        }
        assertEquals(List.of(), blank, "пустые рисунки");
        assertTrue(Icons.gear(16).ink() > 0.1, "шестерёнка");
        assertTrue(Icons.paste().ink() > 0.1, "Вставить в Word");
        assertTrue(Icons.openWord().ink() > 0.1, "Открыть в Word");
        assertTrue(Icons.copyText().ink() > 0.1, "Копировать как текст");
    }

    @Test
    void каждый_пресет_применяется_и_доходит_до_интерфейса() {
        Theme.Preset before = Theme.current();
        try {
            List<String> broken = new ArrayList<>();
            for (Theme.Preset preset : Theme.PRESETS) {
                Theme.apply(preset, false);
                if (!preset.accent().equals(UIManager.getColor("Component.focusColor"))) {
                    broken.add(preset.name() + ": акцентный цвет не дошёл — " + UIManager.getColor("Component.focusColor"));
                }
                if (Theme.dark() != preset.dark() || !Theme.current().equals(preset)) {
                    broken.add(preset.name() + ": тема не применилась");
                }
                String laf = UIManager.getLookAndFeel().getName();
                if (!laf.contains(preset.dark() ? "Dark" : "Light")) broken.add(preset.name() + ": " + laf);
            }
            assertEquals(List.of(), broken);
            // светлые и тёмные пресеты отличаются и цветами панелей
            Theme.apply(lightPreset(), false);
            Color lightPaper = Theme.paper();
            Theme.apply(darkPreset(), false);
            assertTrue(!lightPaper.equals(Theme.paper()), "у тёмной темы другая бумага предпросмотра");
        } finally {
            Theme.apply(before, false);
        }
    }

    private static Theme.Preset lightPreset() {
        return Theme.PRESETS.stream().filter(p -> !p.dark()).findFirst().orElseThrow();
    }

    private static Theme.Preset darkPreset() {
        return Theme.PRESETS.stream().filter(Theme.Preset::dark).findFirst().orElseThrow();
    }
}
