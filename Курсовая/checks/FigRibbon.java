import formulagen.Ribbon;

import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Рисует без экрана (никаких скриншотов) плитки ленты и значки программы —
 * рисунок для пояснительной записки. Всё рисуют настоящие классы программы:
 * TileButton.paintComponent, Icons.Picture.paintIcon, FlatLaf-тема «Голубой».
 *
 * Первый ряд — шесть плиток ленты (вторая в состоянии наведения, третья — нажатия),
 * второй — значки кнопок и образцы девяти пресетов, третий — исходные картинки
 * двух значков, увеличенные в три раза (запас чёткости 2x виден по пикселям).
 *
 * Запуск: java FigRibbon <файл.png>   (нужны target/classes)
 */
public class FigRibbon {
    /** Запас чёткости выходного файла: рисунок в двойном размере. */
    private static final int SCALE = 2;

    public static void main(String[] args) throws Exception {
        Class<?> theme = Class.forName("formulagen.Theme");
        Field fPresets = theme.getDeclaredField("PRESETS");
        fPresets.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Object> presets = (List<Object>) fPresets.get(null);
        Method apply = theme.getDeclaredMethod("apply", Class.forName("formulagen.Theme$Preset"), boolean.class);
        apply.setAccessible(true);
        apply.invoke(null, presets.get(0), false); // «Голубой»: светлая тема, выбор не запоминается

        Ribbon ribbon = new Ribbon();
        Method tile = Ribbon.class.getDeclaredMethod("tile", String.class);
        tile.setAccessible(true);
        String[] groups = {"Дробь", "Корень", "Интеграл", "Крупный оператор", "Скобка", "Матрица"};
        JComponent[] tiles = new JComponent[groups.length];
        int h1 = 0;
        for (int i = 0; i < groups.length; i++) {
            tiles[i] = (JComponent) tile.invoke(ribbon, groups[i]);
            tiles[i].setSize(tiles[i].getPreferredSize());
            h1 = Math.max(h1, tiles[i].getHeight());
        }
        Field hover = tiles[1].getClass().getDeclaredField("hover");
        Field pressed = tiles[2].getClass().getDeclaredField("pressed");
        hover.setAccessible(true);
        pressed.setAccessible(true);
        hover.setBoolean(tiles[1], true);
        pressed.setBoolean(tiles[2], true);

        Class<?> icons = Class.forName("formulagen.Icons");
        Icon[] small = {
                (Icon) call(icons, "gear", 22),
                (Icon) call(icons, "paste"),
                (Icon) call(icons, "openWord"),
                (Icon) call(icons, "copyText"),
                (Icon) call(icons, "more")};
        Icon[] swatches = new Icon[presets.size()];
        for (int i = 0; i < presets.size(); i++) {
            swatches[i] = (Icon) call(icons, "swatch", presets.get(i), 20);
        }

        int pad = 10, gap = 10;
        int cursor = 0, h2 = 0;
        for (JComponent t : tiles) cursor += t.getWidth() + gap;
        int row1 = cursor - gap;              // без промежутка за последней плиткой
        cursor = 0;
        for (Icon ic : small) {
            cursor += ic.getIconWidth() + gap;
            h2 = Math.max(h2, ic.getIconHeight());
        }
        cursor += 12;                         // отбивка перед образцами пресетов
        for (Icon ic : swatches) {
            cursor += ic.getIconWidth() + 4;
            h2 = Math.max(h2, ic.getIconHeight());
        }
        int row2 = cursor - 4;
        BufferedImage gearSrc = source(small[0]), wordSrc = source(small[2]);
        int mag = 3, row3 = gearSrc.getWidth() * mag + 24 + wordSrc.getWidth() * mag;
        int h3 = Math.max(gearSrc.getHeight(), wordSrc.getHeight()) * mag;
        int width = pad + Math.max(row1, Math.max(row2, row3)) + pad;
        int height = pad + h1 + 18 + h2 + 18 + h3 + pad;

        Color background = UIManager.getColor("ToolBar.background");
        Color line = UIManager.getColor("Component.borderColor");
        BufferedImage image = new BufferedImage(width * SCALE, height * SCALE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.scale(SCALE, SCALE);
        g.setColor(background == null ? new Color(0xF2F2F2) : background);
        g.fillRect(0, 0, width, height);
        g.setColor(line == null ? new Color(0xC8C8C8) : line);
        g.setStroke(new BasicStroke(1f));
        g.drawRect(0, 0, width - 1, height - 1);

        int x = pad + (width - 2 * pad - row1) / 2;
        for (JComponent t : tiles) {
            paintAt(g, t, x, pad);
            x += t.getWidth() + gap;
        }

        int y2 = pad + h1 + 18 + (h2 / 2);
        x = pad + (width - 2 * pad - row2) / 2;
        for (Icon ic : small) {
            ic.paintIcon(null, g, x, y2 - ic.getIconHeight() / 2);
            x += ic.getIconWidth() + gap;
        }
        x += 12;
        for (Icon ic : swatches) {
            ic.paintIcon(null, g, x, y2 - ic.getIconHeight() / 2);
            x += ic.getIconWidth() + 4;
        }

        int y3 = pad + h1 + 18 + h2 + 18;
        x = pad + (width - 2 * pad - row3) / 2;
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(gearSrc, x, y3, gearSrc.getWidth() * mag, gearSrc.getHeight() * mag, null);
        g.drawImage(wordSrc, x + gearSrc.getWidth() * mag + 24, y3, wordSrc.getWidth() * mag, wordSrc.getHeight() * mag, null);
        g.dispose();

        File out = new File(args[0]);
        ImageIO.write(image, "png", out);
        System.out.println("written " + out + " " + image.getWidth() + "x" + image.getHeight()
                + " rows=" + row1 + "/" + row2 + "/" + row3 + " h=" + h1 + "/" + h2 + "/" + h3);
    }

    private static Object call(Class<?> owner, String name, Object... args) throws Exception {
        for (Method m : owner.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            boolean ok = true;
            for (int i = 0; i < args.length && ok; i++) {
                Class<?> type = m.getParameterTypes()[i];
                ok = type.isInstance(args[i]) || type == int.class && args[i] instanceof Integer;
            }
            if (!ok) continue;
            m.setAccessible(true);
            return m.invoke(null, args);
        }
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }

    /** Исходная картинка значка (в двойном размере) — то, что программа сжимает при показе. */
    private static BufferedImage source(Icon icon) throws Exception {
        Field f = icon.getClass().getDeclaredField("image");
        f.setAccessible(true);
        return (BufferedImage) f.get(icon);
    }

    /** Компонент рисуется собой самой: paint работает в его собственной системе координат. */
    private static void paintAt(Graphics2D g, JComponent c, int x, int y) {
        Graphics2D copy = (Graphics2D) g.create();
        copy.translate(x, y);
        c.paint(copy);
        copy.dispose();
    }
}
