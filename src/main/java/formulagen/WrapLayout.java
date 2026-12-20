package formulagen;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;

/**
 * Потоковая раскладка, которая честно сообщает свою высоту: когда элементы не
 * помещаются в ширину контейнера, они переносятся на новую строку, и контейнер
 * (например, лента в верхней части панели) становится выше.
 */
final class WrapLayout extends FlowLayout {

    /** Последняя ширина и высота, для которых уже запрошена пересборка — чтобы не зациклиться. */
    private int askedWidth = -1;
    private int askedHeight = -1;

    WrapLayout(int hgap, int vgap) {
        super(FlowLayout.LEFT, hgap, vgap);
    }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        synchronized (target.getTreeLock()) {
            // до первой раскладки ширина ещё не известна — считается одной строкой,
            // а после неё раскладка запрашивает пересборку (см. layoutContainer)
            int width = target.getWidth() > 0 ? target.getWidth()
                    : target.getParent() != null ? target.getParent().getWidth() : 0;
            return new Dimension(width, height(target, width));
        }
    }

    /** Высота содержимого при ширине контейнера width (0 — все элементы в одну строку). */
    private int height(Container target, int width) {
        Insets insets = target.getInsets();
        int available = width > 0 ? width - insets.left - insets.right : Integer.MAX_VALUE / 2;
        int x = 0;
        int y = insets.top;
        int row = 0;
        for (Component c : target.getComponents()) {
            Dimension d = c.getPreferredSize();
            if (x > 0 && x + d.width > available) {
                x = 0;
                y += row + getVgap();
                row = 0;
            }
            x += d.width + getHgap();
            row = Math.max(row, d.height);
        }
        return y + row + insets.bottom;
    }

    @Override
    public void layoutContainer(Container target) {
        super.layoutContainer(target);
        // ширина изменилась, и элементам нужна другая высота — просим родителя выложить нас заново
        int needed = height(target, target.getWidth());
        if (needed != target.getHeight()
                && (askedWidth != target.getWidth() || askedHeight != target.getHeight())) {
            askedWidth = target.getWidth();
            askedHeight = target.getHeight();
            target.revalidate();
        }
    }
}
