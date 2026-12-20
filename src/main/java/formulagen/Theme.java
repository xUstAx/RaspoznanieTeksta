package formulagen;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * Оформление главного окна: пресет «светлое или тёмное + акцентный цвет»
 * и цвета, зависящие от темы (фон области блоков, заливка и рамки блоков,
 * бумага предпросмотра). Выбранный пресет запоминается между запусками.
 */
final class Theme {

    /** Пресет оформления: название, тёмная ли тема, акцентный цвет интерфейса. */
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

    private static final Preferences PREFS = Preferences.userNodeForPackage(Main.class);
    private static final List<Runnable> listeners = new ArrayList<>();
    private static Preset current = load();
    /** Масштаб формулы, блоков и описания (1 — 100%); запоминается между запусками. */
    private static double zoom = loadZoom();

    private Theme() {}

    static Preset current() {
        return current;
    }

    /** Пресет по названию из сохранённых настроек; нет такого — исходный. */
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

    /** Применяет пресет ко всем открытым окнам; save — запомнить выбор. */
    static void apply(Preset preset, boolean save) {
        current = preset;
        if (save) PREFS.put("preset", preset.name());
        applyLaf();
        for (Runnable listener : listeners) listener.run();
        for (Window window : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(window);
        }
    }

    private static void applyLaf() {
        FlatLaf laf = current.dark() ? new FlatDarkLaf() : new FlatLightLaf();
        // акцентный цвет — переменная темы: по нему красятся фокус, выделение, переключатели
        laf.setExtraDefaults(java.util.Map.of("@accentColor",
                String.format("#%06X", current.accent().getRGB() & 0xFFFFFF)));
        FlatLaf.setup(laf);
    }

    /** Задаёт масштаб с шагом 10% (от 50% до 200%); save — запомнить выбор. Возвращает применённое значение. */
    static double setZoom(double value, boolean save) {
        zoom = Math.max(0.5, Math.min(2, Math.round(value * 10) / 10d));
        if (save) PREFS.putDouble("zoom", zoom);
        return zoom;
    }

    /** Слушатель смены пресета: перерисовать значки и цвета, зависящие от темы. */
    static void onChange(Runnable listener) {
        listeners.add(listener);
    }

    static boolean dark() {
        return current.dark();
    }

    static Color accent() {
        return current.accent();
    }

    /** Фон области блоков. */
    static Color canvas() {
        return dark() ? new Color(44, 46, 48) : new Color(251, 251, 251);
    }

    /** Подписи слотов, названия блоков. */
    static Color note() {
        return dark() ? new Color(158, 162, 168) : new Color(120, 120, 120);
    }

    /** Подсказка в пустой формуле и строка состояния. */
    static Color muted() {
        return dark() ? new Color(150, 154, 160) : new Color(120, 120, 120);
    }

    /** Подпись «Описание формулы». */
    static Color label() {
        return dark() ? new Color(190, 193, 198) : new Color(110, 110, 110);
    }

    /** Слот, в котором стоит курсор. */
    static Color active() {
        return dark() ? new Color(120, 165, 250) : new Color(60, 120, 220);
    }

    /** Слот и черта, подсвеченные в место, куда встанет перетаскиваемый блок. */
    static Color drop() {
        return new Color(225, 140, 20);
    }

    static Color dragLine() {
        return dark() ? new Color(200, 200, 200) : new Color(70, 70, 70);
    }

    /** Бумага предпросмотра и формула на ней. */
    static Color paper() {
        return dark() ? new Color(54, 56, 58) : Color.WHITE;
    }

    static Color ink() {
        return dark() ? new Color(235, 235, 235) : Color.BLACK;
    }

    static Color staleInk() {
        return dark() ? new Color(125, 125, 125) : new Color(190, 190, 190);
    }

    /** Текст и линии интерфейса (значки кнопок). */
    static Color icon() {
        return dark() ? new Color(220, 222, 226) : new Color(55, 58, 62);
    }

    /** Цветной лист в значках кнопок Word. */
    static Color sheet() {
        return dark() ? new Color(68, 72, 78) : Color.WHITE;
    }

    /** Заливка рамки блока по его типу. */
    static Color tint(Block.Kind kind) {
        return switch (kind) {
            case FRAC, SQRT, ROOT -> dark() ? new Color(44, 57, 76) : new Color(236, 244, 255);
            case POWER, INDEX, POWER_INDEX -> dark() ? new Color(42, 66, 50) : new Color(236, 248, 236);
            case INTEGRAL, SUM, PROD, LIM -> dark() ? new Color(72, 61, 42) : new Color(255, 245, 228);
            case FUNCTION -> dark() ? new Color(76, 46, 52) : new Color(255, 238, 242);
            default -> dark() ? new Color(58, 50, 74) : new Color(245, 238, 255);
        };
    }

    /** Цвет рамки блока по его типу. */
    static Color line(Block.Kind kind) {
        return switch (kind) {
            case FRAC, SQRT, ROOT -> dark() ? new Color(96, 132, 196) : new Color(130, 170, 230);
            case POWER, INDEX, POWER_INDEX -> dark() ? new Color(96, 152, 104) : new Color(120, 185, 120);
            case INTEGRAL, SUM, PROD, LIM -> dark() ? new Color(196, 150, 84) : new Color(230, 175, 95);
            case FUNCTION -> dark() ? new Color(208, 112, 132) : new Color(225, 120, 145);
            default -> dark() ? new Color(146, 116, 196) : new Color(170, 140, 220);
        };
    }
}
