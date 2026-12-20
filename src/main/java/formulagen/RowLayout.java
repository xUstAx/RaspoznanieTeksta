package formulagen;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.util.ArrayList;
import java.util.List;

/**
 * Горизонтальная раскладка с переносом: блоки, не влезающие в ширину панели,
 * переходят на новую строку и выравниваются по середине строки.
 *
 * Ширина берётся у окна прокрутки, в котором лежит панель, поэтому при
 * сужении окна блоки переносятся заново. Блок шире панели не переносится —
 * панель прокручивается по горизонтали.
 */
final class RowLayout implements LayoutManager {

    private final int hgap;
    private final int vgap;

    RowLayout(int hgap, int vgap) {
        this.hgap = hgap;
        this.vgap = vgap;
    }

    @Override
    public void addLayoutComponent(String name, Component comp) {}

    @Override
    public void removeLayoutComponent(Component comp) {}

    @Override
    public Dimension preferredLayoutSize(Container target) {
        synchronized (target.getTreeLock()) {
            Insets in = target.getInsets();
            int natural = 0;
            int widest = 0;
            int height = 0;
            for (Component c : target.getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = c.getPreferredSize();
                natural += d.width + hgap;
                widest = Math.max(widest, d.width);
                height = Math.max(height, d.height);
            }
            int width = target.getParent() != null ? target.getParent().getWidth() : target.getWidth();
            if (width <= 0) { // панель ещё не размещена: всё в одну строку
                return new Dimension(in.left + in.right + natural, in.top + in.bottom + height);
            }
            return new Dimension(Math.max(width, widest + in.left + in.right),
                    in.top + in.bottom + height(target, width));
        }
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        return preferredLayoutSize(target);
    }

    @Override
    public void layoutContainer(Container target) {
        synchronized (target.getTreeLock()) {
            Insets in = target.getInsets();
            int y = in.top;
            for (List<Component> row : rows(target, target.getWidth())) {
                int height = 0;
                for (Component c : row) height = Math.max(height, c.getPreferredSize().height);
                int x = in.left;
                for (Component c : row) {
                    Dimension d = c.getPreferredSize();
                    c.setBounds(x, y + (height - d.height) / 2, d.width, d.height);
                    x += d.width + hgap;
                }
                y += height + vgap;
            }
        }
    }

    /** Строки, на которые ложатся компоненты при переносе по ширине width. */
    private List<List<Component>> rows(Container target, int width) {
        Insets in = target.getInsets();
        int limit = width - in.left - in.right;
        List<List<Component>> rows = new ArrayList<>();
        List<Component> row = null;
        int x = 0;
        for (Component c : target.getComponents()) {
            if (!c.isVisible()) continue;
            int w = c.getPreferredSize().width;
            if (row == null || x > 0 && x + w > limit) {
                row = new ArrayList<>();
                rows.add(row);
                x = 0;
            }
            row.add(c);
            x += w + hgap;
        }
        return rows;
    }

    /** Высота всех строк с переносом. */
    private int height(Container target, int width) {
        int total = 0;
        for (List<Component> row : rows(target, width)) {
            int height = 0;
            for (Component c : row) height = Math.max(height, c.getPreferredSize().height);
            total += height + vgap;
        }
        return total;
    }
}
