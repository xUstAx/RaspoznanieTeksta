package formulagen;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.UIDefaults;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

// оформление окна: пресет «светлое или тёмное + акцентный цвет» и цвета которые
// зависят от темы (фон области блоков, заливка блоков, бумага предпросмотра).
// выбранный пресет запоминается между запусками
//
// цвета самих кнопок, полей и рамок не выдуманы а берутся у FlatLaf: из его светлой
// и тёмной палитры собирается строка стилей для JavaFX, поэтому окно выглядит так же
// как раньше когда оно было на Swing
final class Theme {

    // пресет оформления: название, тёмная ли тема, акцентный цвет
    record Preset(String name, boolean dark, Color accent) {}

    static final List<Preset> PRESETS = List.of(
            new Preset("Голубой", false, new Color(0x3574F0)),
            new Preset("Зелёный", false, new Color(0x2E9E5B)),
            new Preset("Оранжевый", false, new Color(0xE07A1F)),
            new Preset("Фиолетовый", false, new Color(0x8A5CD6)),
            new Preset("Розовый", false, new Color(0xD2457A)),
            new Preset("Тёмный", true, new Color(0x3574F0)),
            new Preset("Тёмный изумруд", true, new Color(0x2EA36B)),
            new Preset("Тёмный янтарь", true, new Color(0xE08A2E)),
            new Preset("Тёмный аметист", true, new Color(0x9A6FE0)));

    static final Preset DEFAULT = PRESETS.get(0);

    // кегль интерфейса — тот же что FlatLaf ставит по умолчанию (на Windows это Segoe UI 12)
    static final java.awt.Font UI_FONT = new FlatLightLaf().getDefaults().getFont("defaultFont");

    private static final Preferences PREFS = Preferences.userNodeForPackage(Main.class);
    private static final List<Runnable> listeners = new ArrayList<>();
    private static Preset current = load();
    // масштаб формулы, блоков и описания (1 — 100%); запоминается между запусками
    private static double zoom = loadZoom();

    private Theme() {}

    static Preset current() {
        return current;
    }

    // пресет по названию из сохранённых настроек; нет такого — исходный
    private static Preset load() {
        String name = PREFS.get("preset", DEFAULT.name());
        for (Preset p : PRESETS) {
            if (p.name().equals(name)) return p;
        }
        return DEFAULT;
    }

    private static double loadZoom() {
        double saved = PREFS.getDouble("zoom", 1d);
        return Double.isFinite(saved) && saved >= 0.5 && saved <= 2 ? saved : 1d;
    }

    static double zoom() {
        return zoom;
    }

    // меняет пресет; save — запомнить выбор. слушатели перерисовывают значки и цвета
    static void apply(Preset preset, boolean save) {
        current = preset;
        if (save) PREFS.put("preset", preset.name());
        for (Runnable listener : listeners) listener.run();
    }

    // масштаб с шагом 10% (от 50% до 200%); save — запомнить. возвращает то что вышло
    static double setZoom(double value, boolean save) {
        zoom = Math.max(0.5, Math.min(2, Math.round(value * 10) / 10d));
        if (save) PREFS.putDouble("zoom", zoom);
        return zoom;
    }

    // слушатель смены пресета
    static void onChange(Runnable listener) {
        listeners.add(listener);
    }

    static boolean dark() {
        return current.dark();
    }

    static Color accent() {
        return current.accent();
    }

    // стиль для корня сцены: шрифт интерфейса и именованные цвета из палитры
    // FlatLaf (-bg, -button, -field…) плюс свои (-canvas, -drop…). В app.css на них ссылаются правила
    static String style() {
        FlatLaf laf = dark() ? new FlatDarkLaf() : new FlatLightLaf();
        // акцент как и раньше — переменная темы FlatLaf, от неё считаються фокус, выделение, ползунок
        laf.setExtraDefaults(Map.of("@accentColor", web(accent())));
        UIDefaults d = laf.getDefaults();
        StringBuilder css = new StringBuilder("-fx-font-family: '").append(UI_FONT.getFamily())
                .append("'; -fx-font-size: ").append(UI_FONT.getSize2D()).append("px;");
        String[][] fromLaf = {
                {"bg", "Panel.background"}, {"text", "Label.foreground"}, {"muted", "Label.disabledForeground"},
                {"line", "Separator.foreground"}, {"border", "Component.borderColor"}, {"focus", "Component.focusColor"},
                {"accent", "Component.accentColor"}, {"on-accent", "MenuItem.selectionForeground"},
                {"hover-border", "Button.focusedBorderColor"}, {"button", "Button.background"},
                {"button-hover", "Button.hoverBackground"}, {"button-pressed", "Button.pressedBackground"},
                {"field", "TextField.background"}, {"popup", "PopupMenu.background"}, {"popup-border", "PopupMenu.borderColor"},
                {"arrow", "ComboBox.buttonArrowColor"}, {"thumb", "ScrollBar.thumb"}, {"thumb-hover", "ScrollBar.hoverThumbColor"},
                {"slider-track", "Slider.trackColor"}, {"slider-thumb", "Slider.thumbColor"},
                {"slider-thumb-hover", "Slider.hoverThumbColor"}, {"tooltip", "ToolTip.background"}};
        for (String[] pair : fromLaf) color(css, pair[0], d.getColor(pair[1]));
        color(css, "canvas", canvas());
        color(css, "paper", paper());
        color(css, "note", note());
        color(css, "labelc", label());
        color(css, "active", active());
        color(css, "drop", drop());
        color(css, "dragline", dragLine());
        // подложка плитки при наведении и нажатии — полупрозрачный акцент (как в прежней ленте)
        Color a = accent();
        String rgb = a.getRed() + "," + a.getGreen() + "," + a.getBlue();
        css.append(" -tile-hover: rgba(").append(rgb).append(dark() ? ",0.149);" : ",0.11);")
                .append(" -tile-pressed: rgba(").append(rgb).append(",0.188);")
                .append(" -tile-line: rgba(").append(rgb).append(",0.353);");
        return css.toString();
    }

    private static void color(StringBuilder css, String name, Color color) {
        css.append(" -").append(name).append(": ").append(web(color)).append(";");
    }

    // цвет темы для стиля JavaFX: #rrggbb
    static String web(Color color) {
        return String.format("#%06x", color.getRGB() & 0xFFFFFF);
    }

    // тот же цвет как объект JavaFX
    static javafx.scene.paint.Color fx(Color color) {
        return javafx.scene.paint.Color.rgb(color.getRed(), color.getGreen(), color.getBlue());
    }

    // --- свои цвета, которых у FlatLaf нет ---

    // --- свои цвета, которых у FlatLaf нет ---

    // палитра: фон области блоков, подписи слотов, приглушённый текст, подпись «Описание формулы», активный слот,
    // бумага предпросмотра, формула на ней, бледная формула (пока не разобралось), значки кнопок, лист в значках, черта перетаскивания
    private record Palette(Color canvas, Color note, Color muted, Color label, Color active, Color paper,
                            Color ink, Color staleInk, Color icon, Color sheet, Color dragLine) {}

    private static final Palette LIGHT = new Palette(new Color(251, 251, 251), new Color(120, 120, 120),
            new Color(120, 120, 120), new Color(110, 110, 110), new Color(60, 120, 220), Color.WHITE,
            Color.BLACK, new Color(190, 190, 190), new Color(55, 58, 62), Color.WHITE, new Color(70, 70, 70));
    private static final Palette DARK = new Palette(new Color(44, 46, 48), new Color(158, 162, 168),
            new Color(150, 154, 160), new Color(190, 193, 198), new Color(120, 165, 250), new Color(54, 56, 58),
            new Color(235, 235, 235), new Color(125, 125, 125), new Color(220, 222, 226), new Color(68, 72, 78),
            new Color(200, 200, 200));

    private static Palette palette() {
        return dark() ? DARK : LIGHT;
    }

    static Color canvas() { return palette().canvas; }
    static Color note() { return palette().note; }
    static Color muted() { return palette().muted; }
    static Color label() { return palette().label; }
    static Color active() { return palette().active; }
    static Color paper() { return palette().paper; }
    static Color ink() { return palette().ink; }
    static Color staleInk() { return palette().staleInk; }
    static Color icon() { return palette().icon; }
    static Color sheet() { return palette().sheet; }
    static Color dragLine() { return palette().dragLine; }

    // слот и черта, подсвеченные в место куда встанет перетаскиваемый блок
    static Color drop() {
        return new Color(225, 140, 20);
    }

    // цвета рамки блока по его типу: [0] заливка, [1] сама рамка
    private static Color[] colors(Block.Kind kind) {
        boolean d = dark();
        return switch (kind) {
            case FRAC, SQRT, ROOT -> pick(d, 44, 57, 76, 96, 132, 196, 236, 244, 255, 130, 170, 230);
            case POWER, INDEX, POWER_INDEX -> pick(d, 42, 66, 50, 96, 152, 104, 236, 248, 236, 120, 185, 120);
            case INTEGRAL, SUM, PROD, LIM -> pick(d, 72, 61, 42, 196, 150, 84, 255, 245, 228, 230, 175, 95);
            case FUNCTION -> pick(d, 76, 46, 52, 208, 112, 132, 255, 238, 242, 225, 120, 145);
            default -> pick(d, 58, 50, 74, 146, 116, 196, 245, 238, 255, 170, 140, 220);
        };
    }

    // четыре цвета из двенадцати чисел: тёмная пара и светлая пара
    private static Color[] pick(boolean dark, int... c) {
        return dark ? new Color[]{new Color(c[0], c[1], c[2]), new Color(c[3], c[4], c[5])}
                : new Color[]{new Color(c[6], c[7], c[8]), new Color(c[9], c[10], c[11])};
    }

    // заливка рамки блока по его типу
    static Color tint(Block.Kind kind) {
        return colors(kind)[0];
    }

    // цвет рамки блока по его типу
    static Color line(Block.Kind kind) {
        return colors(kind)[1];
    }
}
