package formulagen;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.JToolBar;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Лента блоков — как вкладка «Уравнение» в Word: группы «Символы» и
 * «Структуры». На каждой плитке структура нарисована (JLatexMath); щелчок по
 * рисунку добавляет основной вид, стрелка в углу открывает все виды группы.
 * Частые символы стоят сеткой, остальные — за кнопкой «Ещё».
 */
public class Ribbon extends JToolBar {

    /** Рамка рисунка структуры: одна для всех плиток, чтобы рисунки встали в ряд. */
    private static final int ICON_WIDTH = 44;
    private static final int ICON_HEIGHT = 36;
    private static final float ICON_SIZE = 13f;
    /** Матрица на плитке рисуется мельче: три строки клеток не поместились бы в рамку. */
    private static final float MATRIX_ICON_SIZE = 11f;
    private static final int SYMBOL_BOX = 26;
    private static final int COLUMNS_IN_MORE = 11;

    private final List<Consumer<Block.Template>> listeners = new ArrayList<>();
    /** Плитки групп в порядке ленты. */
    private final Map<String, TileButton> tiles = new LinkedHashMap<>();

    public Ribbon() {
        setFloatable(false);
        setRollover(true);
        setBorder(BorderFactory.createEmptyBorder(5, 8, 2, 8));
        rebuild();
    }

    /** Слушатель: пользователь выбрал на ленте блок или символ. */
    public void onInsert(Consumer<Block.Template> listener) {
        listeners.add(listener);
    }

    /** Перестраивает ленту — рисунки и цвета берутся из текущей темы. */
    void rebuild() {
        removeAll();
        tiles.clear();
        setLayout(new WrapLayout(10, 0));
        add(group(symbols(), "Символы"));
        add(group(structures(), "Структуры"));
        revalidate();
        repaint();
    }

    private void insert(Block.Template template) {
        for (Consumer<Block.Template> listener : listeners) listener.accept(template);
    }

    /** Рисунок структуры по шаблону — в общей рамке, чтобы рисунки ряда стояли по одной линии. */
    private static Icons.Picture picture(Block.Template template, float size) {
        float at = template.kind() == Block.Kind.MATRIX ? Math.min(size, MATRIX_ICON_SIZE) : size;
        return Icons.tex(template.icon(), at).box(ICON_WIDTH, ICON_HEIGHT);
    }

    /** Группа ленты: содержимое и название, повёрнутое вдоль правого края. */
    static JComponent group(JComponent content, String title) {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setOpaque(false);
        panel.add(content, BorderLayout.CENTER);
        panel.add(new VerticalLabel(title), BorderLayout.EAST);
        return panel;
    }

    /** Плитки структур — по одной на группу, в порядке ленты Word; все одной высоты. */
    private JComponent structures() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        int height = 0;
        for (String group : Block.GROUPS) {
            List<Block.Template> templates = Block.TEMPLATES.stream()
                    .filter(t -> t.group().equals(group)).toList();
            Block.Template main = templates.get(0);
            if (row.getComponentCount() > 0) {
                row.add(Box.createHorizontalStrut(2));
                row.add(separator());
                row.add(Box.createHorizontalStrut(2));
            }
            TileButton tile = new TileButton(picture(main, ICON_SIZE), group,
                    () -> insert(main), () -> variants(templates));
            tile.setToolTipText("Добавить: " + main.label() + ". Стрелка в углу — все виды группы");
            tiles.put(group, tile);
            row.add(tile);
            height = Math.max(height, tile.getPreferredSize().height);
        }
        for (TileButton tile : tiles.values()) tile.heightAtLeast(height);
        return row;
    }

    /** Символы: сетка частых знаков и кнопка «Ещё». */
    private JComponent symbols() {
        JPanel group = new JPanel(new BorderLayout(0, 0));
        group.setOpaque(false);
        JPanel grid = new JPanel(new GridLayout(2, 0, 2, 2));
        grid.setOpaque(false);
        for (Block.Template template : Block.SYMBOLS_ON_RIBBON) grid.add(symbol(template));
        group.add(grid, BorderLayout.CENTER);
        TileButton[] more = new TileButton[1];
        more[0] = new TileButton(Icons.more().box(SYMBOL_BOX, SYMBOL_BOX), "Ещё",
                () -> moreSymbols().show(more[0], 0, more[0].getHeight() - 1));
        more[0].setToolTipText("Все символы: знаки, греческие буквы, функции");
        group.add(more[0], BorderLayout.EAST);
        return group;
    }

    /** Кнопка одного символа — только рисунок; название в подсказке. */
    private JButton symbol(Block.Template template) {
        JButton button = new JButton(Icons.tex(template.icon(), 15f).box(SYMBOL_BOX, SYMBOL_BOX));
        button.setToolTipText(template.label());
        button.setFocusable(false); // курсор остаётся в поле формулы
        button.putClientProperty("JToolBar.isRollover", Boolean.TRUE);
        button.putClientProperty("JButton.buttonType", "square");
        button.addActionListener(e -> insert(template));
        return button;
    }

    /** Список видов одной группы: рисунок и название у каждого. */
    private JPopupMenu variants(List<Block.Template> templates) {
        JPopupMenu menu = new JPopupMenu();
        for (Block.Template template : templates) {
            JMenuItem item = new JMenuItem(template.label(), picture(template, ICON_SIZE).box(40, 26));
            item.setToolTipText("Добавить: " + template.label());
            item.addActionListener(e -> insert(template));
            menu.add(item);
        }
        return menu;
    }

    /** Все остальные символы разделами: знаки, греческие буквы, функции. */
    private JPopupMenu moreSymbols() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JPanel grid = null;
        String section = null;
        for (Block.Template template : Block.MORE_SYMBOLS) {
            if (!template.group().equals(section)) {
                section = template.group();
                panel.add(heading(section));
                grid = new JPanel(new GridLayout(0, COLUMNS_IN_MORE, 2, 2));
                panel.add(grid);
            }
            grid.add(symbol(template));
        }
        JPopupMenu menu = new JPopupMenu();
        menu.setBorder(BorderFactory.createEmptyBorder(4, 6, 6, 6));
        menu.add(panel);
        return menu;
    }

    private static JLabel heading(String text) {
        JLabel heading = new JLabel(text);
        Font font = smallFont(Font.BOLD);
        heading.setFont(font);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.setBorder(BorderFactory.createEmptyBorder(4, 2, 3, 0));
        return heading;
    }

    /** Мелкий кегль подписей ленты — масштабируется вместе с кеглем интерфейса. */
    private static Font smallFont(int style) {
        Font base = UIManager.getFont("Label.font");
        return base == null ? new Font(Font.SANS_SERIF, style, 11)
                : base.deriveFont(style, base.getSize2D() * 11f / 13f);
    }

    private static JSeparator separator() {
        JSeparator separator = new JSeparator(JSeparator.VERTICAL);
        separator.setPreferredSize(new Dimension(1, 46));
        return separator;
    }

    // --- проверка без экрана ---

    /** Плитка группы структур. */
    TileButton tile(String group) {
        return tiles.get(group);
    }

    /** Названия групп с плитками — в порядке ленты. */
    List<String> tileGroups() {
        return new ArrayList<>(tiles.keySet());
    }

    /** Название группы вдоль правого края, снизу вверх. */
    private static final class VerticalLabel extends JComponent {
        private final String text;
        private final Font font;

        VerticalLabel(String text) {
            this.text = text;
            this.font = smallFont(Font.PLAIN);
            setFont(font);
            setPreferredSize(new Dimension(getFontMetrics(font).getHeight(),
                    getFontMetrics(font).stringWidth(text) + 2));
        }

        @Override
        public void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(getHeight(), 0);
            g2.rotate(-Math.PI / 2);
            g2.setFont(font);
            Color color = UIManager.getColor("Label.disabledForeground");
            g2.setColor(color == null ? Color.GRAY : color);
            g2.drawString(text, 0, getFontMetrics(font).getAscent());
            g2.dispose();
        }
    }
}
