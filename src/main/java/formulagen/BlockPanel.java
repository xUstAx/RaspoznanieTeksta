package formulagen;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingConstants;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Правая панель: формула в виде блоков.
 *
 * Каждый блок — цветная рамка с названием и кнопкой «×»; внутри — слоты
 * (подписанные места для букв, цифр и вложенных блоков). Правка блока — текст
 * в поле, добавление или удаление блока — сразу пересобирает формулу и
 * сообщает об этом слушателю. Новый блок попадает в то поле, где последним
 * стоял курсор; непустой текст этого поля переходит внутрь блока
 * (набрали «икс», добавили степень — икс окажется в основании).
 * Готовый блок перетаскивается мышью за шапку — внутри своего слота или в
 * другой (из числителя в знаменатель, в основание степени, под корень).
 */
public class BlockPanel extends JScrollPane {

    /** Кегли блоков при масштабе 100%. */
    private static final Font FIELD_FONT = new Font(Font.MONOSPACED, Font.PLAIN, 15);
    private static final Font NOTE_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
    private static final Font SIGN_FONT = new Font(Font.SERIF, Font.PLAIN, 30);
    private static final Font MARK_FONT = new Font(Font.SERIF, Font.ITALIC, 18);
    /** Ширина подписи слота при масштабе 100% — одна для всех, чтобы поля разных слотов стояли друг под другом. */
    private static final int LABEL_WIDTH = 72;
    /** Ширина пустого поля: узкое, а когда в нём курсор — пошире, чтобы было куда набирать. */
    private static final int EMPTY_COLUMNS = 1;
    private static final int FOCUSED_COLUMNS = 4;
    /** Минимальная ширина клетки матрицы. */
    private static final int CELL_WIDTH = 40;
    /** Сдвиг мыши, после которого нажатие на шапку блока считается перетаскиванием. */
    private static final int DRAG_THRESHOLD = 5;

    private static Border slotBorder(Color color) {
        return new CompoundBorder(new LineBorder(color, 1), new EmptyBorder(0, 2, 1, 2));
    }

    private static final Border SLOT_IDLE = new EmptyBorder(1, 3, 2, 3);

    /** Слот, в котором стоит курсор / куда отпустят блок (цвета — из темы). */
    private static Border slotBorder(boolean target) {
        return slotBorder(target ? Theme.drop() : Theme.active());
    }

    /** Кегль базового шрифта, увеличенный в scale раз. */
    private Font scaled(Font font, int size) {
        // именно float: deriveFont(int) меняет начертание, а не размер
        return font.deriveFont((float) px(size));
    }

    /** Размер при текущем масштабе: значение для 100% → пиксели. */
    private int px(double value) {
        return (int) Math.round(value * scale);
    }

    /** Корневой слот — вся формула. */
    private Block.Slot root = Blocks.empty();
    /** Черта в том месте, куда встанет перетаскиваемый блок (в координатах полотна); null — блок не тащат. */
    private Rectangle marker;
    private final JPanel canvas = new JPanel(new RowLayout(8, 8)) {
        @Override
        protected void paintChildren(Graphics g) {
            super.paintChildren(g);
            if (marker == null) return;
            g.setColor(Theme.drop());
            g.fillRect(marker.x, marker.y, marker.width, marker.height);
        }
    };
    private final List<Runnable> listeners = new ArrayList<>();
    /** Поля ввода на панели и их места в модели. */
    private final List<FieldRef> fields = new ArrayList<>();
    private final List<SlotView> slotViews = new ArrayList<>();
    /** Элементы слотов на панели — поля и рамки блоков — и их места в модели. */
    private final List<Item> items = new ArrayList<>();
    /** Поле, где последним стоял курсор: туда добавляется новый блок. */
    private FieldRef active;
    /** Поле, в которое панель сама поставила курсор: выделять набранное в нём не нужно. */
    private FieldRef caretToEnd;
    /** Идущее перетаскивание блока; null — блок не тащат. */
    private Drag drag;
    /** Масштаб блоков: 1 — 100%. */
    private double scale = 1;

    /** Где в модели лежит элемент слота: слот и номер блока в нём. */
    private record Place(Block.Slot slot, int index) {}

    /** Поле ввода на панели и его место в модели. */
    private record FieldRef(JTextField field, Place place) {}

    /** Элемент слота на панели (поле или рамка блока) и его место в модели. */
    private record Item(Block block, Place place, JComponent component) {}

    /**
     * Куда встанет перетаскиваемый блок: в слот slot перед элементом anchor
     * (after = false) или после него; anchor == null — в конец слота.
     */
    record Drop(Block.Slot slot, Block anchor, boolean after) {}

    public BlockPanel() {
        setViewportView(canvas);
        canvas.setBackground(Theme.canvas());
        canvas.setBorder(new EmptyBorder(10, 10, 10, 10));
        // при изменении ширины окна блоки переносятся заново
        getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                canvas.revalidate();
            }
        });
        rebuild(null, false);
    }

    // --- работа с формулой ---

    /** Показывает формулу в виде блоков (перестраивает панель); курсор, стоявший в поле блоков, остаётся в поле с тем же номером. */
    public void showFormula(Ast.Row formula) {
        int caret = focusedField();
        root = Blocks.of(formula);
        rebuild(null, false);
        if (caret >= 0 && !fields.isEmpty()) putCaret(fields.get(Math.min(caret, fields.size() - 1)));
    }

    /** Масштаб блоков (1 — 100%): кегли полей, подписей и знаков; курсор, стоявший в поле, остаётся в нём. */
    public void setScale(double value) {
        if (value == scale) return;
        scale = value;
        int caret = focusedField();
        Place place = active == null ? null : active.place();
        rebuild(null, false);
        if (caret >= 0 && !fields.isEmpty()) {
            putCaret(fields.get(Math.min(caret, fields.size() - 1)));
        } else if (place != null) {
            for (FieldRef ref : fields) {
                if (ref.place().equals(place)) active = ref;
            }
        }
    }

    /** Номер поля, в котором стоит курсор; -1 — курсора в полях блоков нет. */
    private int focusedField() {
        for (int i = 0; i < fields.size(); i++) {
            if (fields.get(i).field().isFocusOwner()) return i;
        }
        return -1;
    }

    /** Формула, собранная из блоков. Бросает FormulaException, если текст какого-то поля не разбирается. */
    public Ast.Row formula() {
        return Blocks.formula(root);
    }

    /** Слушатель правок блоков: текст в поле, добавление, удаление или перестановка блока. */
    public void onChange(Runnable listener) {
        listeners.add(listener);
    }

    /** Добавляет блок из меню в поле, где стоял курсор (а если такого нет — в конец формулы). */
    public void insert(Block.Template template) {
        Block added = Block.from(template);
        if (added.kind == Block.Kind.TEXT) {
            appendSymbol(added.text);
            return;
        }
        Place place = target();
        // в имени функции и её основании — только текст: блоки добавляются в аргумент функции
        while (place.slot().plain) {
            Block owner = owner(root, place.slot());
            Block.Slot argument = owner.slots.get(owner.slots.size() - 1);
            place = new Place(argument, argument.items.size() - 1);
        }
        Block.Slot slot = place.slot;
        Block field = slot.items.get(place.index);
        // непустой текст поля, где стоял курсор, переходит внутрь блока
        if (focused() && added.kind.main >= 0 && !field.text.isBlank()) {
            added.slots.get(added.kind.main).items.get(0).text = field.text;
            field.text = "";
        }
        if (added.kind.consumesRest()) {
            // всё, что шло дальше в этом слоте, — выражение большого оператора
            Block.Slot body = added.expression();
            int last = slot.items.size() - 1;
            // последнее поле остаётся на месте, но только пустое: набранное в нём уходит в выражение
            boolean stays = slot.items.get(last).kind == Block.Kind.TEXT && slot.items.get(last).text.isBlank();
            int tailEnd = Math.max(place.index + 1, stays ? last : last + 1);
            body.items.addAll(slot.items.subList(place.index + 1, tailEnd));
            Block.normalize(body);
            slot.items.subList(place.index + 1, tailEnd).clear();
        }
        slot.items.add(place.index + 1, added);
        slot.items.add(place.index + 2, Block.text(""));
        rebuild(firstEmpty(added), true);
        fire();
    }

    /** Символ или функция из меню дописывается в текущее поле. */
    private void appendSymbol(String symbol) {
        Place place = target();
        Block field = place.slot.items.get(place.index);
        field.text = SynGen.appendLeaf(field.text, Parser.parse(symbol).items().get(0));
        rebuild(place, true);
        fire();
    }

    /** Удаляет блок; курсор переходит в поле перед ним. */
    private void delete(Block block) {
        Place place = find(root, block);
        if (place == null) return;
        place.slot.items.remove(place.index);
        Block.normalize(place.slot);
        rebuild(new Place(place.slot, Math.max(0, place.index - 1)), true);
        fire();
    }

    /** Поле, куда добавляется новый блок: последнее активное или последнее в формуле. */
    private Place target() {
        if (focused()) return active.place();
        return lastPlace(root);
    }

    /** Стоит ли курсор в одном из полей панели. */
    private boolean focused() {
        return active != null && fields.contains(active);
    }

    /** Последнее поле слота: после большого оператора это поле его выражения. */
    private Place lastPlace(Block.Slot slot) {
        for (int i = slot.items.size() - 1; i >= 0; i--) {
            Block b = slot.items.get(i);
            if (b.kind == Block.Kind.TEXT && !hidden(slot, i)) return new Place(slot, i);
            if (b.kind.consumesRest()) return lastPlace(b.expression());
        }
        return new Place(slot, Math.max(0, slot.items.size() - 1));
    }

    /** Курсор после добавления блока — в первое пустое поле нового блока. */
    private Place firstEmpty(Block added) {
        for (Block.Slot slot : added.slots) {
            boolean empty = slot.items.stream().allMatch(b -> b.text.isBlank());
            if (empty) return new Place(slot, slot.items.size() - 1);
        }
        Block.Slot last = added.slots.get(added.slots.size() - 1);
        return new Place(last, last.items.size() - 1);
    }

    /** Поле сразу после большого оператора не показывается: всё следующее — его выражение. */
    private static boolean hidden(Block.Slot slot, int index) {
        return index > 0 && slot.items.get(index - 1).kind.consumesRest();
    }

    /** Слот и номер блока в нём (поиск по всему дереву). */
    private static Place find(Block.Slot slot, Block block) {
        int index = slot.items.indexOf(block);
        if (index >= 0) return new Place(slot, index);
        for (Block b : slot.items) {
            for (Block.Slot inner : b.slots) {
                Place place = find(inner, block);
                if (place != null) return place;
            }
        }
        return null;
    }

    /** Блок, которому принадлежит слот. */
    private static Block owner(Block.Slot slot, Block.Slot wanted) {
        for (Block b : slot.items) {
            for (Block.Slot inner : b.slots) {
                if (inner == wanted) return b;
                Block deeper = owner(inner, wanted);
                if (deeper != null) return deeper;
            }
        }
        return null;
    }

    /** Оформление по теме: фон, подписи и рамки блоков. */
    void refreshTheme() {
        canvas.setBackground(Theme.canvas());
        rebuild(active == null ? null : active.place(), false);
    }

    /** Русское название переменной в поле («икс», «альфа») заменяется буквой (x, α). */
    private void renameVariable(FieldRef ref, Block block) {
        RuWords.Tagged known = RuWords.DICT.get(RuWords.normalize(block.text));
        if (known == null || known.tag() != RuWords.Tag.VAR || known.payload().equals(block.text)) return;
        block.text = known.payload();
        rebuild(ref.place, false);
        fire();
    }

    // --- построение панели ---

    /** Перестраивает панель по модели; focus — поле, которое становится местом добавления блоков (и получает курсор, если moveFocus). */
    private void rebuild(Place focus, boolean moveFocus) {
        if (drag != null) {
            endDrag(drag);
            drag = null;
        }
        canvas.removeAll();
        fields.clear();
        slotViews.clear();
        items.clear();
        active = null;
        caretToEnd = null;
        if (root.items.size() == 1 && root.items.get(0).text.isBlank()) {
            JLabel hint = new JLabel("Формула пуста: напишите описание слева или добавьте блок с ленты выше");
            hint.setFont(scaled(new Font(Font.SANS_SERIF, Font.PLAIN, 14), 14));
            hint.setForeground(Theme.muted());
            canvas.add(hint);
        }
        for (JComponent c : components(root, FIELD_TIP)) canvas.add(c);
        canvas.revalidate();
        canvas.repaint();
        if (focus == null) return;
        for (FieldRef ref : fields) {
            if (ref.place().equals(focus)) {
                if (moveFocus) putCaret(ref);
                else active = ref;
            }
        }
    }

    /** Курсор — в конец поля; поле становится местом добавления новых блоков. */
    private void putCaret(FieldRef ref) {
        active = ref;
        Block block = ref.place().slot().items.get(ref.place().index());
        resize(ref.field(), block, true);
        ref.field().setCaretPosition(ref.field().getText().length());
        caretToEnd = ref;
        ref.field().requestFocusInWindow();
    }

    /** Элементы слота — поля и блоки в порядке следования. */
    private List<JComponent> components(Block.Slot slot, String tip) {
        List<JComponent> out = new ArrayList<>();
        for (int i = 0; i < slot.items.size(); i++) {
            if (hidden(slot, i)) continue;
            Block b = slot.items.get(i);
            JComponent c = b.kind == Block.Kind.TEXT ? textField(slot, i, b, tip) : view(b);
            items.add(new Item(b, new Place(slot, i), c));
            out.add(c);
        }
        return out;
    }

    /** Подсказка поля слота по умолчанию. */
    private static final String FIELD_TIP = "Буквы, цифры и знаки: x, 2, a+b, alpha, sin(x)";

    private JTextField textField(Block.Slot slot, int index, Block block, String tip) {
        JTextField field = new JTextField(block.text, columns(block.text));
        field.setFont(scaled(FIELD_FONT, 15));
        sizeToText(field);
        field.setToolTipText(tip);
        field.setAlignmentY(0.5f);
        FieldRef ref = new FieldRef(field, new Place(slot, index));
        fields.add(ref);
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                setActive(ref);
                resize(field, block, true);
                if (caretToEnd == ref) {
                    // после вставки или удаления блока набор продолжается в конце поля:
                    // выделение всего текста (так поле получает курсор от внешнего вида) снимается
                    caretToEnd = null;
                    field.setCaretPosition(field.getText().length());
                }
            }

            @Override
            public void focusLost(FocusEvent e) {
                if (caretToEnd == ref) caretToEnd = null;
                if (fields.contains(ref)) resize(field, block, false);
                renameVariable(ref, block);
            }
        });
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                typed();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                typed();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                typed();
            }

            private void typed() {
                block.text = field.getText();
                field.setColumns(columns(block.text));
                sizeToText(field);
                field.revalidate();
                fire();
            }
        });
        return field;
    }

    /** Поле — по длине текста и не шире; пустое поле с курсором — пошире. */
    private static void resize(JTextField field, Block block, boolean focused) {
        field.setColumns(block.text.isBlank() && focused ? FOCUSED_COLUMNS : columns(block.text));
        sizeToText(field);
        field.revalidate();
    }

    /** Поле — по длине текста и не шире. */
    private static void sizeToText(JTextField field) {
        field.setMaximumSize(field.getPreferredSize());
    }

    /** Курсор в поле: слот подсвечивается, новое место добавления блоков запоминается. */
    private void setActive(FieldRef ref) {
        active = ref;
        for (SlotView view : slotViews) view.setActive(false);
        for (Component c = ref.field().getParent(); c != null; c = c.getParent()) {
            if (c instanceof SlotView view) {
                view.setActive(true);
                break;
            }
        }
    }

    /** Курсор в поле номер number (поля нумеруются по порядку на панели) — для проверок без экрана. */
    void focusField(int number) {
        setActive(fields.get(number));
    }

    private void fire() {
        for (Runnable listener : listeners) listener.run();
    }

    private static int columns(String text) {
        if (text.isBlank()) return EMPTY_COLUMNS;
        return Math.max(2, Math.min(28, text.length() + 1));
    }

    // --- перетаскивание блоков ---

    /** Идущее перетаскивание: блок, его рамка, слоты внутри него и место, куда он встанет (null — отпускать нельзя). */
    private static final class Drag {
        final Block block;
        final JComponent frame;
        /** Слот самого блока и всех блоков внутри него: внутрь себя блок не встает. */
        final Set<Block.Slot> own = new HashSet<>();
        Drop drop;

        Drag(Block block, JComponent frame) {
            this.block = block;
            this.frame = frame;
            collect(block, own);
        }

        private static void collect(Block block, Set<Block.Slot> slots) {
            for (Block.Slot slot : block.slots) {
                slots.add(slot);
                for (Block inner : slot.items) collect(inner, slots);
            }
        }
    }

    /**
     * Блок берут мышью за шапку — её полосу или название: нажали, потащили —
     * блок встал в другое место, в том числе в другой слот.
     */
    private void draggable(JComponent handle, Component title, Block block, JComponent frame) {
        for (Component c : new Component[]{handle, title}) {
            c.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        }
        handle.setToolTipText("Перетащите блок за шапку — он встанет в другое место формулы, "
                + "в том числе в другое поле: числитель, основание, выражение");
        // точка нажатия на полотне; null — кнопка не нажата
        Point[] pressed = {null};
        MouseAdapter buttons = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                pressed[0] = SwingUtilities.isLeftMouseButton(e) ? point(e) : null;
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                pressed[0] = null;
                if (drag == null) return;
                Drag finished = drag;
                drag = null;
                Drop target = finished.drop;
                endDrag(finished);
                if (target != null) move(finished.block, target);
            }
        };
        MouseMotionAdapter motion = new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                Point start = pressed[0];
                // рамку могли убрать с панели (формула перестроилась) — тогда тянуть уже нечего
                if (start == null || drag == null && !e.getComponent().isDisplayable()) return;
                Point p = point(e);
                if (drag == null) {
                    if (p.distance(start) < DRAG_THRESHOLD || find(root, block) == null) return;
                    drag = startDrag(block, frame);
                }
                track(drag, p);
            }
        };
        for (Component c : new Component[]{handle, title}) {
            c.addMouseListener(buttons);
            c.addMouseMotionListener(motion);
        }
    }

    private Drag startDrag(Block block, JComponent frame) {
        frame.setBorder(frameBorder(block.kind, true));
        return new Drag(block, frame);
    }

    /** Подсвечивает место, куда встанет блок, если его отпустить в точке p. */
    private void track(Drag d, Point p) {
        Drop found = dropAt(d.own, d.block, p);
        if (Objects.equals(found, d.drop)) return;
        d.drop = found;
        marker = found == null ? null : marker(found);
        for (SlotView view : slotViews) view.setTarget(found != null && view.slot == found.slot());
        canvas.setCursor(found == null ? Cursor.getDefaultCursor()
                : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        canvas.repaint();
    }

    private void endDrag(Drag d) {
        d.frame.setBorder(frameBorder(d.block.kind, false));
        d.drop = null;
        marker = null;
        for (SlotView view : slotViews) view.setTarget(false);
        canvas.setCursor(null);
        canvas.repaint();
    }

    /**
     * Куда встанет блок, если его отпустить в точке p полотна: у ближайшей
     * границы элементов того слота, над которым стоит курсор (вложенный слот
     * важнее внешнего — «от» интеграла, а не вся формула). null — сюда ставить
     * нельзя: в самого себя или за пределами панели.
     */
    private Drop dropAt(Set<Block.Slot> own, Block block, Point p) {
        if (block.kind == Block.Kind.TEXT) return null; // поле не перетаскивают — его правят текстом
        if (!dropsAllowedAt(p)) return null;
        Block.Slot slot = root;
        for (SlotView view : slotViews) { // вложенные слоты записаны раньше внешних: первое совпадение — самый глубокий
            if (bounds(view).contains(p)) {
                slot = view.slot;
                break;
            }
        }
        if (own.contains(slot)) return null;
        // большой оператор всегда последний в слоте: всё, что после него, — его выражение
        if (block.kind.consumesRest()) {
            Block.Slot end = endSlot(slot); // конец слота может оказаться внутри самого блока — тогда он остаётся на месте
            return own.contains(end) ? null : new Drop(end, null, false);
        }
        Item nearest = null;
        boolean after = false;
        int best = Integer.MAX_VALUE;
        for (Item item : items) {
            if (item.place().slot() != slot) continue;
            Rectangle r = bounds(item.component());
            int left = Math.abs(p.x - r.x);
            int right = Math.abs(p.x - r.x - r.width);
            if (left < best) {
                best = left;
                nearest = item;
                after = false;
            }
            if (right < best) {
                best = right;
                nearest = item;
                after = true;
            }
        }
        if (nearest == null || nearest.block() == block) return null; // на прежнем месте
        if (after && nearest.block().kind.consumesRest()) {
            return new Drop(endSlot(nearest.block().expression()), null, false);
        }
        return new Drop(slot, nearest.block(), after);
    }

    /** Блок можно отпустить только над областью блоков (полотно и свободное место под ним). */
    private boolean dropsAllowedAt(Point p) {
        int width = Math.max(canvas.getWidth(), getViewport().getWidth());
        int height = Math.max(canvas.getHeight(), getViewport().getHeight());
        return p.x >= 0 && p.y >= 0 && p.x < width && p.y < height;
    }

    /** Конец слота: если слот заканчивается большим оператором — конец его выражения. */
    private static Block.Slot endSlot(Block.Slot slot) {
        for (int i = slot.items.size() - 1; i >= 0; i--) {
            Block b = slot.items.get(i);
            if (b.kind != Block.Kind.TEXT) return b.kind.consumesRest() ? endSlot(b.expression()) : slot;
        }
        return slot;
    }

    /** Черта в месте вставки: у той границы элемента слота, к которой привязан блок. */
    private Rectangle marker(Drop d) {
        Item item = d.anchor() == null ? lastItem(d.slot()) : item(d.anchor());
        if (item == null) return null;
        Rectangle r = bounds(item.component());
        int x = d.anchor() == null || d.after() ? r.x + r.width : r.x;
        return new Rectangle(x - 1, r.y - 3, 3, r.height + 6);
    }

    private Item item(Block block) {
        for (Item item : items) {
            if (item.block() == block) return item;
        }
        return null;
    }

    /** Последний показанный элемент слота. */
    private Item lastItem(Block.Slot slot) {
        Item last = null;
        for (Item item : items) {
            if (item.place().slot() == slot) last = item;
        }
        return last;
    }

    /** Границы компонента в координатах полотна. */
    private Rectangle bounds(Component c) {
        Rectangle r = new Rectangle(c.getX(), c.getY(), c.getWidth(), c.getHeight());
        for (Container p = c.getParent(); p != null && p != canvas; p = p.getParent()) r.translate(p.getX(), p.getY());
        return r;
    }

    /** Точка события мыши в координатах полотна. */
    private Point point(MouseEvent e) {
        Point p = e.getPoint();
        for (Component c = e.getComponent(); c != null && c != canvas; c = c.getParent()) p.translate(c.getX(), c.getY());
        return p;
    }

    /** Переставляет блок на место target и сообщает слушателям. */
    private void move(Block block, Drop target) {
        Place from = find(root, block);
        if (from == null || target.anchor() == block) return;
        Block.Slot source = from.slot();
        List<Block> list = new ArrayList<>(target.slot().items);
        list.remove(block);
        int at = target.anchor() == null ? list.size() : list.indexOf(target.anchor()) + (target.after() ? 1 : 0);
        list.add(at, block);
        // соседние поля склеиваются: в слоте, откуда блок унесли, и на новом месте
        List<Block> placed = Block.normalized(list);
        List<Block> left = source == target.slot() ? placed : Block.normalized(without(source, block));
        if (same(source.items, left) && same(target.slot().items, placed)) return; // отпущен там же, где был
        // курсор был в поле блоков — переходит в поле после переставленного блока; иначе остаётся, где был
        boolean focus = active != null && active.field().isFocusOwner();
        source.items.clear();
        source.items.addAll(left);
        target.slot().items.clear();
        target.slot().items.addAll(placed);
        rebuild(new Place(target.slot(), target.slot().items.indexOf(block) + 1), focus);
        fire();
    }

    /** Слот без одного блока. */
    private static List<Block> without(Block.Slot slot, Block block) {
        List<Block> rest = new ArrayList<>(slot.items);
        rest.remove(block);
        return rest;
    }

    /** Одинаковые ли последовательности блоков: та же конструкция в каждом месте, у полей — тот же текст. */
    private static boolean same(List<Block> a, List<Block> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Block x = a.get(i);
            Block y = b.get(i);
            boolean sameField = x.kind == Block.Kind.TEXT && y.kind == Block.Kind.TEXT && x.text.equals(y.text);
            if (x != y && !sameField) return false;
        }
        return true;
    }

    /** Корневой слот — вся формула (для проверок). */
    Block.Slot root() {
        return root;
    }

    /** Рамка блока на панели (для проверок). */
    JComponent frame(Block block) {
        Item item = item(block);
        return item == null ? null : item.component();
    }

    /** Место, куда встанет блок, если его отпустить в точке p полотна; null — сюда ставить нельзя (для проверок). */
    Drop dropAt(Block block, Point p) {
        Set<Block.Slot> own = new HashSet<>();
        Drag.collect(block, own);
        return dropAt(own, block, p);
    }

    /** Перетаскивание без мыши: блок переносится туда, куда указывает точка p полотна (для проверок). */
    void dragTo(Block block, Point p) {
        Drag d = startDrag(block, frame(block));
        track(d, p);
        Drop target = d.drop;
        endDrag(d);
        if (target != null) move(block, target);
    }

    // --- блоки ---

    /** Рамка блока: цвет по типу, шапка с названием и кнопкой «×», внутри — слоты. */
    private JComponent view(Block b) {
        JPanel frame = new JPanel(new BorderLayout(0, 1));
        frame.setBackground(Theme.tint(b.kind));
        frame.setBorder(frameBorder(b.kind, false));
        JLabel title = new JLabel(b.title());
        title.setFont(scaled(NOTE_FONT, 11));
        title.setForeground(Theme.note());
        JPanel header = header(b, title);
        draggable(header, title, b, frame);
        frame.add(header, BorderLayout.NORTH);
        frame.add(body(b), BorderLayout.CENTER);
        return frame;
    }

    private static Border frameBorder(Block.Kind kind, boolean dragged) {
        return new CompoundBorder(new LineBorder(dragged ? Theme.dragLine() : Theme.line(kind)),
                new EmptyBorder(1, 5, 5, 5));
    }

    private JComponent body(Block b) {
        return switch (b.kind) {
            case FRAC -> fraction(b);
            case SQRT -> radical(b, false);
            case ROOT -> radical(b, true);
            case POWER -> script(b, "^", false, true);
            case INDEX -> script(b, "_", true, false);
            case POWER_INDEX -> script(b, "", true, true);
            case INTEGRAL, SUM, PROD -> bigOp(b);
            case LIM -> lim(b);
            case BRACKETS -> brackets(b);
            case ACCENT -> accent(b);
            case FUNCTION -> function(b);
            case MATRIX -> matrixView(b);
            default -> throw new IllegalStateException("У текстового блока нет рамки: " + b.kind);
        };
    }

    /** Шапка блока: название слева, кнопка «×» справа. */
    private JPanel header(Block b, JLabel title) {
        JPanel header = new JPanel(new BorderLayout(0, 0));
        header.setOpaque(false);
        header.add(title, BorderLayout.WEST);
        JButton remove = new JButton("\u00D7");
        remove.setFont(scaled(new Font(Font.SANS_SERIF, Font.PLAIN, 14), 14));
        remove.setForeground(Theme.note());
        remove.setContentAreaFilled(false);
        remove.setBorder(new EmptyBorder(0, 4, 0, 0));
        remove.setToolTipText("Удалить блок");
        remove.setFocusable(false); // курсор остаётся в поле
        remove.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        remove.addActionListener(e -> delete(b));
        header.add(remove, BorderLayout.EAST);
        return header;
    }

    /** Дробь: числитель над чертой, знаменатель под ней; высота каждой части — по содержимому. */
    private JComponent fraction(Block b) {
        return column(new SlotView(b.slots.get(0)), stretch(new JSeparator()), new SlotView(b.slots.get(1)));
    }

    /** Корень: [степень] √ — подкоренное выражение с чертой сверху. */
    private JComponent radical(Block b, boolean degree) {
        JPanel p = row();
        if (degree) p.add(new SlotView(b.slots.get(0)));
        p.add(sign("\u221A"));
        p.add(new SlotView(b.slots.get(b.slots.size() - 1), true));
        return p;
    }

    /** Степень и/или индекс: основание, затем показатель (приподнят) и индекс (опущен). */
    private JComponent script(Block b, String mark, boolean sub, boolean sup) {
        JPanel p = row(new SlotView(b.slots.get(0)));
        if (sub && sup) {
            p.add(column(new SlotView(b.slots.get(1)), new SlotView(b.slots.get(2))));
        } else {
            int lift = px(10);
            p.add(mark(mark));
            p.add(sup
                    ? column(new SlotView(b.slots.get(1)), Box.createVerticalStrut(lift))
                    : column(Box.createVerticalStrut(lift), new SlotView(b.slots.get(1))));
        }
        return p;
    }

    /** Интеграл, сумма, произведение: знак, [по], пределы (до над от) и выражение. */
    private JComponent bigOp(Block b) {
        int first = b.kind == Block.Kind.INTEGRAL ? 0 : 1;
        JPanel p = row(sign(b.variant));
        if (first == 1) p.add(new SlotView(b.slots.get(0)));
        p.add(column(new SlotView(b.slots.get(first + 1)), new SlotView(b.slots.get(first))));
        p.add(new SlotView(b.slots.get(first + 2)));
        return p;
    }

    /** Предел, максимум, минимум: знак с условием снизу, затем выражение. */
    private JComponent lim(Block b) {
        JPanel condition = row(new SlotView(b.slots.get(1)), mark("\u2192"), new SlotView(b.slots.get(2)));
        return row(column(mark(b.variant.isEmpty() ? "lim" : b.variant), condition), new SlotView(b.slots.get(0)));
    }

    private JComponent brackets(Block b) {
        return row(sign(String.valueOf(b.open)), new SlotView(b.slots.get(0)), sign(String.valueOf(b.close)));
    }

    /** Функция: имя, ниже справа — основание (у логарифма), затем аргумент в скобках: sin(x), log₂(x). */
    private JComponent function(Block b) {
        JPanel p = row(new SlotView(b.slots.get(0), "Имя функции: sin, cos, exp, ln, log"));
        p.add(column(Box.createVerticalStrut(px(9)),
                new SlotView(b.slots.get(1), "Основание логарифма — цифра или буква")));
        p.add(sign("("));
        p.add(new SlotView(b.slots.get(2)));
        p.add(sign(")"));
        return p;
    }

    /** Матрица: клетки по строкам и столбцам между скобками; в любую клетку можно вписать буквы или перетащить блок. */
    private JComponent matrixView(Block b) {
        JPanel grid = new JPanel(new GridLayout(b.rows, b.cols, 6, 4));
        grid.setOpaque(false);
        for (Block.Slot cell : b.slots) grid.add(new SlotView(cell, "Клетка матрицы", CELL_WIDTH));
        return row(sign(String.valueOf(b.open)), grid, sign(String.valueOf(b.close)));
    }

    /** Акцент: значок над выражением. */
    private JComponent accent(Block b) {
        String glyph = switch (b.variant) {
            case "vec" -> "\u2192";
            case "hat" -> "\u02C6";
            case "tilde" -> "\u02DC";
            case "dot" -> "\u02D9";
            case "ddot" -> "\u00A8";
            case "dddot" -> "\u22EF";
            case "acute" -> "\u00B4";
            case "grave" -> "\u0060";
            case "check" -> "\u02C7";
            case "breve" -> "\u02D8";
            default -> "\u00AF";
        };
        JLabel mark = new JLabel(glyph, SwingConstants.CENTER);
        mark.setFont(scaled(new Font(Font.SERIF, Font.PLAIN, 22), 22));
        mark.setForeground(Theme.label());
        return column(stretch(mark), new SlotView(b.slots.get(0)));
    }

    // --- элементы блока ---

    /** Слот: подпись слева (если есть), затем поля и вложенные блоки; с чертой сверху — подкоренное выражение. Подсвечивается, когда в нём курсор или куда отпустят блок. */
    private final class SlotView extends JPanel {
        final Block.Slot slot;
        private boolean active;
        private boolean target;

        SlotView(Block.Slot slot, boolean overline) {
            this(slot, FIELD_TIP, 0, overline);
        }

        SlotView(Block.Slot slot) {
            this(slot, false);
        }

        /** Слот с подсказкой полей tip (имя функции, её основание). */
        SlotView(Block.Slot slot, String tip) {
            this(slot, tip, 0, false);
        }

        /** Слот с подсказкой полей tip и наименьшей шириной minWidth (клетка матрицы). */
        SlotView(Block.Slot slot, String tip, int minWidth) {
            this(slot, tip, minWidth, false);
        }

        private SlotView(Block.Slot slot, String tip, int minWidth, boolean overline) {
            this.slot = slot;
            setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
            setOpaque(false);
            setBorder(SLOT_IDLE);
            if (!slot.label.isEmpty()) add(label(slot.label));
            JComponent content = row(components(slot, tip).toArray(new Component[0]));
            if (overline) content = column(stretch(new JSeparator()), content); // корневая черта: √‾‾‾
            if (minWidth > 0) {
                int pad = Math.max(0, (minWidth - content.getPreferredSize().width) / 2);
                content.setBorder(new EmptyBorder(0, pad, 0, pad));
            }
            add(content);
            slotViews.add(this);
        }

        void setActive(boolean on) {
            active = on;
            updateBorder();
        }

        void setTarget(boolean on) {
            target = on;
            updateBorder();
        }

        private void updateBorder() {
            setBorder(target ? slotBorder(true) : active ? slotBorder(false) : SLOT_IDLE);
        }
    }

    /** Подпись слота фиксированной ширины, прижата к полю. */
    private JLabel label(String text) {
        JLabel label = new JLabel(text, SwingConstants.RIGHT);
        label.setFont(scaled(NOTE_FONT, 11));
        label.setForeground(Theme.note());
        Dimension size = new Dimension(px(LABEL_WIDTH), label.getPreferredSize().height);
        label.setPreferredSize(size);
        label.setMaximumSize(size);
        return label;
    }

    /** Растянуть по ширине в вертикальном столбце: черта дроби, корневая черта, значок акцента. */
    private static <T extends JComponent> T stretch(T component) {
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height));
        return component;
    }

    /** Строка элементов; если места больше, чем нужно, — по центру. */
    private static JPanel row(Component... items) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.add(Box.createHorizontalGlue());
        for (Component c : items) p.add(c);
        p.add(Box.createHorizontalGlue());
        return p;
    }

    private static JPanel column(Component... items) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        for (Component c : items) p.add(c);
        return p;
    }

    /** Крупный знак блока: √, ∫, скобка. */
    private JLabel sign(String text) {
        JLabel label = new JLabel(text);
        label.setFont(scaled(SIGN_FONT, 30));
        return fit(label);
    }

    /** Мелкий знак между слотами: ^, _, →, lim. */
    private JLabel mark(String text) {
        JLabel label = new JLabel(text);
        label.setFont(scaled(MARK_FONT, 18));
        label.setForeground(Theme.note());
        return fit(label);
    }

    /** Подпись своего размера — не растягивается в столбце. */
    private static JLabel fit(JLabel label) {
        label.setMaximumSize(label.getPreferredSize());
        return label;
    }
}
