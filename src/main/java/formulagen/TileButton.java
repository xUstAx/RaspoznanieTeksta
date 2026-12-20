package formulagen;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Кнопка в стиле ленты Office: рисунок сверху, подпись снизу (в две строки),
 * при наведении — светлая подложка. У кнопки со списком вариантов в правом
 * нижнем углу стрелка: щелчок по значку делает основное действие, щелчок по
 * углу открывает список.
 */
final class TileButton extends JComponent {

    private static final int SIDE = 4;
    private static final int ICON_TOP = 5;
    private static final int CAPTION_TOP = 3;
    private static final int CAPTION_BOTTOM = 5;
    /** Ширина полосы стрелки в правом нижнем углу. */
    private static final int ARROW_AREA = 14;
    /** Более широкая подпись переносится по словам. */
    private static final int CAPTION_WIDTH = 78;

    private final Icon icon;
    private final List<String> lines = new ArrayList<>();
    private final Font font;
    private final FontMetrics metrics;
    private final Runnable action;
    private final Supplier<JPopupMenu> menu;
    private final Icon arrow = Icons.arrow();
    private boolean hover;
    private boolean pressed;
    /** Наименьшая высота кнопки (0 — по содержимому). */
    private int minHeight;

    TileButton(Icon icon, String caption, Runnable action) {
        this(icon, caption, action, null);
    }

    TileButton(Icon icon, String caption, Runnable action, Supplier<JPopupMenu> menu) {
        this.icon = icon;
        this.action = action;
        this.menu = menu;
        Font base = UIManager.getFont("Label.font");
        this.font = base == null ? new Font(Font.SANS_SERIF, Font.PLAIN, 11)
                : base.deriveFont(base.getSize2D() * 11f / 13f);
        this.metrics = getFontMetrics(font);
        lines.addAll(wrap(caption));
        setFocusable(false); // курсор остаётся в поле формулы
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hover = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = false;
                pressed = false;
                repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                pressed = true;
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                boolean fire = pressed && contains(e.getPoint());
                pressed = false;
                repaint();
                if (fire) click(e.getX());
            }
        });
    }

    /** Щелчок по кнопке: у стрелки открывает список, иначе делает основное действие. */
    private void click(int x) {
        if (menu != null && x >= getWidth() - ARROW_AREA) openMenu();
        else doClick();
    }

    /** Основное действие кнопки (для проверок — без мыши). */
    void doClick() {
        action.run();
    }

    /** Список вариантов под кнопкой. */
    void openMenu() {
        if (menu == null) return;
        menu.get().show(this, 0, getHeight() - 1);
    }

    /** Имеет ли кнопка список вариантов. */
    boolean hasMenu() {
        return menu != null;
    }

    /** Минимальная высота кнопки: в ряду все кнопки одинаковой высоты, а их рисунки — на одной линии. */
    void heightAtLeast(int height) {
        minHeight = height;
    }

    /** Высота рисунка с подписью — без запаса до minHeight. */
    int contentHeight() {
        return ICON_TOP + icon.getIconHeight() + CAPTION_TOP
                + lines.size() * metrics.getHeight() + CAPTION_BOTTOM;
    }

    /** Подпись кнопки. */
    String caption() {
        return String.join(" ", lines);
    }

    private List<String> wrap(String caption) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : caption.split("\\s+")) {
            if (line.length() > 0 && metrics.stringWidth(line + " " + word) > CAPTION_WIDTH) {
                out.add(line.toString());
                line.setLength(0);
            }
            line.append(line.length() > 0 ? " " : "").append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    @Override
    public Dimension getPreferredSize() {
        int width = icon.getIconWidth();
        for (String line : lines) width = Math.max(width, metrics.stringWidth(line));
        return new Dimension(width + 2 * SIDE, Math.max(contentHeight(), minHeight));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0;
        int top = (getHeight() - contentHeight()) / 2; // кнопка выше рисунка — рисунок по центру
        Color accent = Theme.accent();
        int red = accent.getRed();
        int green = accent.getGreen();
        int blue = accent.getBlue();
        if (hover || pressed) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(red, green, blue, pressed ? 48 : Theme.dark() ? 38 : 28));
            g.fill(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1.5f, getHeight() - 1.5f, 4, 4));
        }
        icon.paintIcon(this, g, (getWidth() - icon.getIconWidth()) / 2, top + ICON_TOP);
        Color text = UIManager.getColor("Label.foreground");
        g.setColor(text == null ? Color.BLACK : text);
        g.setFont(font);
        int y = top + ICON_TOP + icon.getIconHeight() + CAPTION_TOP + metrics.getAscent();
        for (String line : lines) {
            g.drawString(line, (getWidth() - metrics.stringWidth(line)) / 2, y);
            y += metrics.getHeight();
        }
        if (menu != null) {
            arrow.paintIcon(this, g, getWidth() - ARROW_AREA + 4, getHeight() - 9);
        }
        if (pressed) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(red, green, blue, 90));
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1.5f, getHeight() - 1.5f, 4, 4));
        }
    }
}
