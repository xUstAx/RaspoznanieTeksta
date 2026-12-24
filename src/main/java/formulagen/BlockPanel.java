package formulagen;

import javafx.event.EventHandler;
import javafx.css.PseudoClass;
import javafx.geometry.HPos;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

// правая панель: формула в виде блоков
//
// каждый блок это цветная рамка с названием и кнопкой «×», внутри слоты (подписанные
// места для букв, цифр и вложенных блоков). любое изменение (текст в поле, добавили
// или удалили блок) сразу пересобирает формулу и сообщает об этом слушателю.
// новый блок попадает в поле где последним стоял курсор, а если там уже был текст,
// он переходит внутрь блока (набрали «икс», добавили степень — икс окажется в основании).
// готовый блок можно тащить мышью за шапку — внутри своего слота или в другой
// (из числителя в знаменатель, в основание степени, под корень)
public class BlockPanel extends ScrollPane {

    // ширина подписи слота при масштабе 100% — одна для всех, чтоб поля разных слотов стояли друг под другом
    private static final int LABEL_WIDTH = 72;
    // ширина пустого поля: узкое, а когда в нём курсор — пошире, есть куда набирать
    private static final int EMPTY_COLUMNS = 1;
    private static final int FOCUSED_COLUMNS = 4;
    // минимальная ширина клетки матрицы
    private static final int CELL_WIDTH = 40;
    // сдвиг мыши после которого нажатие на шапку считается перетаскиванем
    private static final int DRAG_THRESHOLD = 5;
    // ширина знака в Courier New 15 и поля вокруг текста (рамка + отступы), в пикселях при 100%
    private static final double CHAR_WIDTH = 9;
    private static final int FIELD_INSETS = 14;
    // подсказка поля слота по умолчанию
    private static final String FIELD_TIP = "Буквы, цифры и знаки: x, 2, a+b, alpha, sin(x)";

    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
    private static final PseudoClass TARGET = PseudoClass.getPseudoClass("target");
    private static final PseudoClass DRAGGED = PseudoClass.getPseudoClass("dragged");

    // значок над выражением для каждого акцента
    private static final Map<String, String> ACCENT_GLYPHS = Map.of(
            "vec", "\u2192", "hat", "\u02C6", "tilde", "\u02DC", "dot", "\u02D9", "ddot", "\u00A8",
            "dddot", "\u22EF", "acute", "\u00B4", "grave", "\u0060", "check", "\u02C7", "breve", "\u02D8");

    // корневой слот — вся формула
    private Block.Slot root = Blocks.empty();
    // черта в том месте куда встанет перетаскиваемый блок (в координатах полотна); null — блок не тащат
    private Rectangle2D marker;
    private final FlowPane canvas = new FlowPane(8, 8);
    private final Rectangle markerRect = new Rectangle();
    // полотно и черта вставки друг на друге
    private final StackPane sheet = new StackPane();
    private final List<Runnable> listeners = new ArrayList<>();
    // поля ввода на панели и их места в модели
    private final List<FieldRef> fields = new ArrayList<>();
    private final List<SlotView> slotViews = new ArrayList<>();
    // элементы слотов на панели — поля и рамки блоков — и их места в модели
    private final List<Item> items = new ArrayList<>();
    // поле где последним стоял курсор: туда добавляется новый блок
    private FieldRef active;
    // идущее перетаскивание блока; null — блок не тащат
    private Drag drag;
    // масштаб блоков: 1 — 100%
    private double scale = 1;

    // где в модели лежит элемент слота: слот и номер блока в нём
    private record Place(Block.Slot slot, int index) {}

    // поле ввода на панели и его место в модели
    private record FieldRef(TextField field, Place place) {}

    // элемент слота на панели (поле или рамка блока) и его место в модели
    private record Item(Block block, Place place, Node node) {}

    // куда встанет перетаскиваемый блок: в слот slot перед элементом anchor
    // (after = false) или после него; anchor == null — в конец слота
    record Drop(Block.Slot slot, Block anchor, boolean after) {}

    public BlockPanel() {
        canvas.getStyleClass().add("canvas");
        canvas.setRowValignment(VPos.CENTER); // ниже лежат по середине ряда
        canvas.setAlignment(Pos.CENTER); // а сам ряд по середине полотна
        StackPane.setAlignment(canvas, Pos.TOP_LEFT);
        markerRect.setManaged(false);
        markerRect.setMouseTransparent(true);
        markerRect.setVisible(false);
        sheet.getChildren().addAll(canvas, markerRect);
        setContent(sheet);
        setFitToWidth(true);
        rebuild(null, false);
    }

    // --- работа с формулой ---

    // показывает формулу блоками (перестраивает панель); курсор оставшийся в поле блоков остаётся в поле с тем же номером
    public void showFormula(Ast.Row formula) {
        int caret = focusedField();
        root = Blocks.of(formula);
        rebuild(null, false);
        if (caret >= 0 && !fields.isEmpty()) putCaret(fields.get(Math.min(caret, fields.size() - 1)));
    }

    // масштаб блоков (1 — 100%): кегли полей, подписей и знаков; курсор остаётся в своём поле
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

    // номер поля в котором стоит курсор; -1 — курсора в полях блоков нет
    private int focusedField() {
        for (int i = 0; i < fields.size(); i++) {
            if (fields.get(i).field().isFocused()) return i;
        }
        return -1;
    }

    // формула собранная из блоков. бросает FormulaException если текст какого-то поля не разбирается
    public Ast.Row formula() {
        return Blocks.formula(root);
    }

    // слушатель правок блоков: текст в поле, добавление, удаление или перестановка блока
    public void onChange(Runnable listener) {
        listeners.add(listener);
    }

    // добавляет блок из меню в поле где стоял курсор (а если такого нет — в конец формулы)
    public void insert(Block.Template template) {
        Block added = Block.from(template);
        if (added.kind == Block.Kind.TEXT) {
            appendSymbol(added.text);
            return;
        }
        Place place = target();
        // в имени функции и её основании только текст: блоки добавляются в аргумент функции
        while (place.slot().plain) {
            Block owner = owner(root, place.slot());
            Block.Slot argument = owner.slots.get(owner.slots.size() - 1);
            place = new Place(argument, argument.items.size() - 1);
        }
        Block.Slot slot = place.slot;
        Block field = slot.items.get(place.index);
        // непустой текст поля где стоял курсор переходит внутрь блока
        if (focused() && added.kind.main >= 0 && !field.text.isBlank()) {
            added.slots.get(added.kind.main).items.get(0).text = field.text;
            field.text = "";
        }
        if (added.kind.consumesRest()) {
            // всё что шло дальше в этом слоте — выражение большого оператора
            Block.Slot body = added.expression();
            int last = slot.items.size() - 1;
            // последнее поле остаётся на месте но только пустое: набранное в нём уходит в выражение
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

    // символ или функция из меню дописывается в текущее поле
    private void appendSymbol(String symbol) {
        Place place = target();
        Block field = place.slot.items.get(place.index);
        field.text = SynGen.appendLeaf(field.text, Parser.parse(symbol).items().get(0));
        rebuild(place, true);
        fire();
    }

    // удаляет блок; курсор переходит в поле перед ним
    private void delete(Block block) {
        Place place = find(root, block);
        if (place == null) return;
        place.slot.items.remove(place.index);
        Block.normalize(place.slot);
        rebuild(new Place(place.slot, Math.max(0, place.index - 1)), true);
        fire();
    }

    // поле куда добавляется новый блок: последнее активное или последнее в формуле
    private Place target() {
        if (focused()) return active.place();
        return lastPlace(root);
    }

    // стоит ли курсор в одном из полей панели
    private boolean focused() {
        return active != null && fields.contains(active);
    }

    // последнее поле слота: после большого оператора это поле его выражения
    private Place lastPlace(Block.Slot slot) {
        for (int i = slot.items.size() - 1; i >= 0; i--) {
            Block b = slot.items.get(i);
            if (b.kind == Block.Kind.TEXT && !hidden(slot, i)) return new Place(slot, i);
            if (b.kind.consumesRest()) return lastPlace(b.expression());
        }
        return new Place(slot, Math.max(0, slot.items.size() - 1));
    }

    // курсор после добавления блока — в первое пустое поле нового блока
    private Place firstEmpty(Block added) {
        for (Block.Slot slot : added.slots) {
            boolean empty = slot.items.stream().allMatch(b -> b.text.isBlank());
            if (empty) return new Place(slot, slot.items.size() - 1);
        }
        Block.Slot last = added.slots.get(added.slots.size() - 1);
        return new Place(last, last.items.size() - 1);
    }

    // поле сразу после большого оператора не показывается: всё следующее — его выражение
    private static boolean hidden(Block.Slot slot, int index) {
        return index > 0 && slot.items.get(index - 1).kind.consumesRest();
    }

    // слот и номер блока в нём (поиск по всему дереву)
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

    // блок которому принадлежит слот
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

    void refreshTheme() {
        rebuild(active == null ? null : active.place(), false);
    }

    // русское название переменной в поле («икс», «альфа») заменяется буквой (x, α)
    private void renameVariable(FieldRef ref, Block block) {
        RuWords.Tagged known = RuWords.DICT.get(RuWords.normalize(block.text));
        if (known == null || known.tag() != RuWords.Tag.VAR || known.payload().equals(block.text)) return;
        block.text = known.payload();
        rebuild(ref.place, false);
        fire();
    }

    // --- построение панели ---

    // перестраивает панель по модели; focus — поле которое становится местом добавления блоков (и получает курсор если moveFocus)
    private void rebuild(Place focus, boolean moveFocus) {
        if (drag != null) {
            endDrag(drag);
            drag = null;
        }
        canvas.getChildren().clear();
        fields.clear();
        slotViews.clear();
        items.clear();
        active = null;
        if (root.items.size() == 1 && root.items.get(0).text.isBlank()) {
            Label hint = new Label("Формула пуста: напишите описание слева или добавьте блок с ленты выше");
            hint.setFont(sans(14));
            hint.getStyleClass().add("hint");
            canvas.getChildren().add(hint);
        }
        canvas.getChildren().addAll(components(root, FIELD_TIP));
        if (focus == null) return;
        for (FieldRef ref : fields) {
            if (ref.place().equals(focus)) {
                if (moveFocus) putCaret(ref);
                else active = ref;
            }
        }
    }

    // курсор — в конец поля; поле становится местом добавления новых блоков
    private void putCaret(FieldRef ref) {
        active = ref;
        fit(ref.field(), ref.place().slot().items.get(ref.place().index()), true);
        ref.field().positionCaret(ref.field().getText().length());
        ref.field().requestFocus();
    }

    // элементы слота — поля и блоки в порядке следования
    private List<Node> components(Block.Slot slot, String tip) {
        List<Node> out = new ArrayList<>();
        for (int i = 0; i < slot.items.size(); i++) {
            if (hidden(slot, i)) continue;
            Block b = slot.items.get(i);
            Node c = b.kind == Block.Kind.TEXT ? textField(slot, i, b, tip) : view(b);
            items.add(new Item(b, new Place(slot, i), c));
            out.add(c);
        }
        return out;
    }

    private TextField textField(Block.Slot slot, int index, Block block, String tip) {
        TextField field = new TextField(block.text);
        field.setFont(mono(15));
        field.setStyle("-fx-padding: 3px 6px;"); // повыше чем у обычного поля: так высота как была в Swing (27 px)
        Tooltip.install(field, new Tooltip(tip));
        fit(field, block, false);
        FieldRef ref = new FieldRef(field, new Place(slot, index));
        fields.add(ref);
        field.focusedProperty().addListener((o, was, is) -> {
            if (is) {
                setActive(ref);
                fit(field, block, true);
            } else {
                if (fields.contains(ref)) fit(field, block, false);
                renameVariable(ref, block);
            }
        });
        field.textProperty().addListener((o, was, is) -> {
            block.text = is;
            fit(field, block, field.isFocused());
            fire();
        });
        return field;
    }

    // поле — по длинне текста и не шире; пустое поле с курсором пошире
    private void fit(TextField field, Block block, boolean focused) {
        int columns = block.text.isBlank() ? (focused ? FOCUSED_COLUMNS : EMPTY_COLUMNS)
                : Math.max(2, Math.min(28, block.text.length() + 1));
        field.setPrefWidth(FIELD_INSETS + columns * CHAR_WIDTH * scale);
    }

    // курсор в поле: слот подсвечивается, запоминается новое место добавления блоков
    private void setActive(FieldRef ref) {
        active = ref;
        for (SlotView view : slotViews) view.setActive(false);
        for (Node c = ref.field().getParent(); c != null; c = c.getParent()) {
            if (c instanceof SlotView view) {
                view.setActive(true);
                break;
            }
        }
    }

    // курсор в поле номер number (поля нумеруются по порядку на панели) — для проверок без экрана
    void focusField(int number) {
        setActive(fields.get(number));
    }

    private void fire() {
        for (Runnable listener : listeners) listener.run();
    }

    // --- перетаскивание блоков ---

    // идущее перетаскивание: блок, его рамка, слоты внутри него и место куда он встанет (null — отпускать нельзя)
    private static final class Drag {
        final Block block;
        final Region frame;
        // слот самого блока и всех блоков внутри него: внутрь себя блок не встаёт
        final Set<Block.Slot> own = new HashSet<>();
        Drop drop;

        Drag(Block block, Region frame) {
            this.block = block;
            this.frame = frame;
            collect(block, own);
        }

        static void collect(Block block, Set<Block.Slot> slots) {
            for (Block.Slot slot : block.slots) {
                slots.add(slot);
                for (Block inner : slot.items) collect(inner, slots);
            }
        }
    }

    // блок берут мышью за шапку — её полосу или название: нажали, потащили —
    // блок встал в другое место, в том числе в другой слот
    private void draggable(Node handle, Node title, Block block, Region frame) {
        for (Node c : new Node[]{handle, title}) c.setCursor(Cursor.MOVE);
        Tooltip.install(handle, new Tooltip("Перетащите блок за шапку — он встанет в другое место формулы, "
                + "в том числе в другое поле: числитель, основание, выражение"));
        Point2D[] pressed = {null};
        EventHandler<MouseEvent> press = e -> pressed[0] = e.isPrimaryButtonDown() && !onRemoveButton(e) ? point(e) : null;
        EventHandler<MouseEvent> motion = e -> {
            Point2D start = pressed[0];
            // рамку могли убрать с панели (формула перестроилась) — тогда тянуть уже нечего
            if (start == null || drag == null && frame.getParent() == null) return;
            Point2D p = point(e);
            if (drag == null) {
                if (p.distance(start) < DRAG_THRESHOLD || find(root, block) == null) return;
                frame.pseudoClassStateChanged(DRAGGED, true);
                drag = new Drag(block, frame);
            }
            track(drag, p);
        };
        EventHandler<MouseEvent> release = e -> {
            pressed[0] = null;
            if (drag == null) return;
            Drag finished = drag;
            drag = null;
            finish(finished);
        };
        for (Node c : new Node[]{handle, title}) {
            c.addEventHandler(MouseEvent.MOUSE_PRESSED, press);
            c.addEventHandler(MouseEvent.MOUSE_DRAGGED, motion);
            c.addEventHandler(MouseEvent.MOUSE_RELEASED, release);
        }
    }

    // щелчок по «×» — удаление блока, а не начало перетаскивания
    private static boolean onRemoveButton(MouseEvent e) {
        for (Node n = e.getTarget() instanceof Node node ? node : null; n != null; n = n.getParent()) {
            if (n.getStyleClass().contains("remove")) return true;
        }
        return false;
    }

    // подсвечивает место куда встанет блок если его отпустить в точке p
    private void track(Drag d, Point2D p) {
        Drop found = dropAt(d.own, d.block, p);
        if (Objects.equals(found, d.drop)) return;
        d.drop = found;
        marker = found == null ? null : marker(found);
        showMarker();
        for (SlotView view : slotViews) view.pseudoClassStateChanged(TARGET, found != null && view.slot == found.slot());
        canvas.setCursor(found == null ? null : Cursor.HAND);
    }

    // конец перетаскивания: снять подсветку и если есть куда — переставить блок
    private void finish(Drag d) {
        Drop target = d.drop;
        endDrag(d);
        if (target != null) move(d.block, target);
    }

    private void endDrag(Drag d) {
        d.frame.pseudoClassStateChanged(DRAGGED, false);
        d.drop = null;
        marker = null;
        showMarker();
        for (SlotView view : slotViews) view.pseudoClassStateChanged(TARGET, false);
        canvas.setCursor(null);
    }

    // черта вставки — на том месте полотна, куда встанет блок
    private void showMarker() {
        markerRect.setVisible(marker != null);
        if (marker != null) {
            markerRect.setX(marker.getMinX());
            markerRect.setY(marker.getMinY());
            markerRect.setWidth(marker.getWidth());
            markerRect.setHeight(marker.getHeight());
            markerRect.setFill(Theme.fx(Theme.drop()));
        }
    }

    // куда встанет блок если его отпустить в точке p полотна: у ближайшей
    // границы элементов того слота над которым стоит курсор (вложенный слот
    // важнее внешнего — «от» интеграла, а не вся формула). null — сюда ставить
    // нельзя: в самого себя или за пределами панели
    private Drop dropAt(Set<Block.Slot> own, Block block, Point2D p) {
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
        // большой оператор всегда последний в слоте: всё что после него — его выражение
        if (block.kind.consumesRest()) {
            Block.Slot end = endSlot(slot); // конец слота может оказаться внутри самого блока — тогда он остаётся на месте
            return own.contains(end) ? null : new Drop(end, null, false);
        }
        Item nearest = null;
        boolean after = false;
        double best = Double.MAX_VALUE;
        for (Item item : items) {
            if (item.place().slot() != slot) continue;
            Rectangle2D r = bounds(item.node());
            double left = Math.abs(p.getX() - r.getMinX());
            double right = Math.abs(p.getX() - r.getMaxX());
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

    // блок можно отпустить только над областью блоков (полотно и свободное место под ним)
    private boolean dropsAllowedAt(Point2D p) {
        double width = Math.max(canvas.getWidth(), sheet.getWidth());
        double height = Math.max(canvas.getHeight(), sheet.getHeight());
        return p.getX() >= 0 && p.getY() >= 0 && p.getX() < width && p.getY() < height;
    }

    // конец слота: если слот заканчивается большим оператором — конец его выражения
    private static Block.Slot endSlot(Block.Slot slot) {
        for (int i = slot.items.size() - 1; i >= 0; i--) {
            Block b = slot.items.get(i);
            if (b.kind != Block.Kind.TEXT) return b.kind.consumesRest() ? endSlot(b.expression()) : slot;
        }
        return slot;
    }

    // черта в месте вставки: у той границы элемента слота к которой привязан блок
    private Rectangle2D marker(Drop d) {
        Item item = d.anchor() == null ? lastItem(d.slot()) : item(d.anchor());
        if (item == null) return null;
        Rectangle2D r = bounds(item.node());
        double x = d.anchor() == null || d.after() ? r.getMaxX() : r.getMinX();
        return new Rectangle2D(x - 1, r.getMinY() - 3, 3, r.getHeight() + 6);
    }

    private Item item(Block block) {
        return items.stream().filter(item -> item.block() == block).findFirst().orElse(null);
    }

    // последний показанный элемент слота
    private Item lastItem(Block.Slot slot) {
        return items.stream().filter(item -> item.place().slot() == slot).reduce((first, last) -> last).orElse(null);
    }

    // границы элемента в координатах полотна
    Rectangle2D bounds(Node node) {
        Point2D at = sheet.sceneToLocal(node.localToScene(0, 0));
        return new Rectangle2D(at.getX(), at.getY(), node.getLayoutBounds().getWidth(), node.getLayoutBounds().getHeight());
    }

    // точка события мыши в координатах полотна
    private Point2D point(MouseEvent e) {
        return sheet.sceneToLocal(e.getSceneX(), e.getSceneY());
    }

    // переставляет блок на место target и сообщает слушателям
    private void move(Block block, Drop target) {
        Place from = find(root, block);
        if (from == null || target.anchor() == block) return;
        Block.Slot source = from.slot();
        List<Block> list = new ArrayList<>(target.slot().items);
        list.remove(block);
        int at = target.anchor() == null ? list.size() : list.indexOf(target.anchor()) + (target.after() ? 1 : 0);
        list.add(at, block);
        // соседние поля склеиваются: в слоте откуда блок унесли, и на новом месте
        List<Block> placed = Block.normalized(list);
        List<Block> left = source == target.slot() ? placed
                : Block.normalized(source.items.stream().filter(b -> b != block).toList());
        if (same(source.items, left) && same(target.slot().items, placed)) return; // отпущен там же где был
        // курсор был в поле блоков — переходит в поле после переставленного блока; иначе остаётся где был
        boolean focus = active != null && active.field().isFocused();
        source.items.clear();
        source.items.addAll(left);
        target.slot().items.clear();
        target.slot().items.addAll(placed);
        rebuild(new Place(target.slot(), target.slot().items.indexOf(block) + 1), focus);
        fire();
    }

    // одинаковые ли последовательности блоков: та же конструкция в каждом месте, у полей — тот же текст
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

    // корневой слот — вся формула (для проверок)
    Block.Slot root() {
        return root;
    }

    // рамка блока на панели (для проверок)
    Region frame(Block block) {
        Item item = item(block);
        return item == null ? null : (Region) item.node();
    }

    // поля ввода в порядке следования на панели (для проверок)
    List<TextField> fieldNodes() {
        return fields.stream().map(FieldRef::field).toList();
    }

    // элементы полотна в порядке следования (для проверок)
    List<Node> canvasItems() {
        return List.copyOf(canvas.getChildren());
    }

    // ширина полотна (для проверок раскладки)
    double canvasWidth() {
        return canvas.getWidth();
    }

    // место куда встанет блок если его отпустить в точке p полотна; null — сюда ставить нельзя (для проверок)
    Drop dropAt(Block block, Point2D p) {
        Set<Block.Slot> own = new HashSet<>();
        Drag.collect(block, own);
        return dropAt(own, block, p);
    }

    // перетаскивание без мыши: блок переносится туда куда указывает точка p полотна (для проверок)
    void dragTo(Block block, Point2D p) {
        Region frame = frame(block);
        frame.pseudoClassStateChanged(DRAGGED, true);
        Drag d = new Drag(block, frame);
        track(d, p);
        finish(d);
    }

    // --- блоки ---

    // рамка блока: цвет по типу, шапка с названием и кнопкой «×», внутри — слоты
    private Region view(Block b) {
        VBox frame = new VBox();
        frame.getStyleClass().add("block");
        frame.setStyle("-tint: " + Theme.web(Theme.tint(b.kind)) + "; -edge: " + Theme.web(Theme.line(b.kind)) + ";");
        frame.setSpacing(1);
        Label title = new Label(b.title());
        title.setFont(sans(11));
        title.getStyleClass().add("title");
        Node header = header(b, title);
        draggable(header, title, b, frame);
        frame.getChildren().addAll(header, body(b));
        return frame;
    }

    private Node body(Block b) {
        return switch (b.kind) {
            case FRAC -> column(slot(b.slots.get(0)), rule(), slot(b.slots.get(1)));
            case SQRT -> row(sign("\u221A"), slot(b.slots.get(0), FIELD_TIP, 0, true));
            case ROOT -> row(slot(b.slots.get(0)), sign("\u221A"), slot(b.slots.get(1), FIELD_TIP, 0, true));
            case POWER -> row(slot(b.slots.get(0)), mark("^"), column(slot(b.slots.get(1)), strut(px(10))));
            case INDEX -> row(slot(b.slots.get(0)), mark("_"), column(strut(px(10)), slot(b.slots.get(1))));
            case POWER_INDEX -> row(slot(b.slots.get(0)), column(slot(b.slots.get(1)), slot(b.slots.get(2))));
            case INTEGRAL, SUM, PROD -> bigOp(b);
            case LIM -> lim(b);
            case BRACKETS -> row(sign(String.valueOf(b.open)), slot(b.slots.get(0)), sign(String.valueOf(b.close)));
            case ACCENT -> accent(b);
            case FUNCTION -> row(slot(b.slots.get(0), "Имя функции: sin, cos, exp, ln, log", 0, false),
                    column(strut(px(9)), slot(b.slots.get(1), "Основание логарифма — цифра или буква", 0, false)),
                    sign("("), slot(b.slots.get(2)), sign(")"));
            // производная: выражение и штрихи над линией — как показатель степени
            case DERIV -> row(slot(b.slots.get(0), FIELD_TIP, 0, false),
                    column(mark("\u2032".repeat(Integer.parseInt(b.variant))), strut(px(10))));
            case MATRIX, CASES -> matrixView(b);
            default -> throw new IllegalStateException("У текстового блока нет рамки: " + b.kind);
        };
    }

    // шапка блока: название слева, кнопка «×» справа
    private Node header(Block b, Label title) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button remove = new Button("\u00D7");
        remove.getStyleClass().add("remove");
        remove.setFont(sans(14));
        remove.setTooltip(new Tooltip("Удалить блок"));
        remove.setFocusTraversable(false); // курсор остаётся в поле
        remove.setCursor(Cursor.HAND);
        remove.setOnAction(e -> delete(b));
        return new HBox(title, gap, remove);
    }

    // интеграл, сумма, произведение: знак, [по], пределы (до над от) и выражение
    private Node bigOp(Block b) {
        boolean integral = b.kind == Block.Kind.INTEGRAL;
        int first = integral ? 0 : 1;
        HBox p = row(sign(b.variant));
        if (!integral) p.getChildren().add(slot(b.slots.get(0)));
        p.getChildren().add(column(slot(b.slots.get(first + 1)), slot(b.slots.get(first))));
        p.getChildren().add(slot(b.slots.get(first + 2)));
        return p;
    }

    // предел, максимум, минимум: знак с условием снизу, затем выражение
    private Node lim(Block b) {
        return row(column(mark(b.variant.isEmpty() ? "lim" : b.variant),
                row(slot(b.slots.get(1)), mark("\u2192"), slot(b.slots.get(2)))), slot(b.slots.get(0)));
    }

    // матрица: клетки по строкам и столбцам между скобками; в любую клетку можно вписать буквы или перетащить блок.
    // у системы и совокупности скобка только слева (close == 0), строки прижаты к ней
    private Node matrixView(Block b) {
        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(4);
        for (int i = 0; i < b.slots.size(); i++) {
            Node cell = slot(b.slots.get(i), "Клетка матрицы", CELL_WIDTH, false);
            grid.add(cell, i % b.cols, i / b.cols);
            GridPane.setHalignment(cell, b.close == 0 ? HPos.LEFT : HPos.CENTER);
            GridPane.setValignment(cell, VPos.CENTER);
        }
        if (b.close == 0) return row(sign(String.valueOf(b.open)), grid);
        return row(sign(String.valueOf(b.open)), grid, sign(String.valueOf(b.close)));
    }

    // акцент: значок над выражением
    private Node accent(Block b) {
        Label mark = new Label(ACCENT_GLYPHS.getOrDefault(b.variant, "\u00AF"));
        mark.setFont(serif(22, FontPosture.REGULAR));
        mark.setAlignment(Pos.CENTER);
        mark.setMaxWidth(Double.MAX_VALUE); // растянуть на всю ширину столбца
        mark.setTextFill(Theme.fx(Theme.label()));
        return column(mark, slot(b.slots.get(0)));
    }

    // --- элементы блока ---

    private SlotView slot(Block.Slot slot) {
        return new SlotView(slot, FIELD_TIP, 0, false);
    }

    // tip — подсказка у полей слота, minWidth — минимальная ширина (у клеток матрицы), overline — черта сверху у корня
    private SlotView slot(Block.Slot slot, String tip, int minWidth, boolean overline) {
        return new SlotView(slot, tip, minWidth, overline);
    }

    // слот: подпись слева (если есть), затем поля и вложенные блоки; с чертой
    // сверху — подкоренное выражение. подсвечивается когда в нём курсор или
    // куда отпустят блок
    private final class SlotView extends HBox {
        final Block.Slot slot;

        SlotView(Block.Slot slot, String tip, int minWidth, boolean overline) {
            getStyleClass().add("slot");
            setAlignment(Pos.CENTER_LEFT);
            this.slot = slot;
            setMinWidth(minWidth);
            if (!slot.label.isEmpty()) getChildren().add(slotLabel(slot.label));
            Node content = row(components(slot, tip).toArray(new Node[0]));
            if (overline) content = column(rule(), content); // корневая черта: √‾‾‾
            getChildren().add(content);
            slotViews.add(this);
        }

        void setActive(boolean on) {
            pseudoClassStateChanged(ACTIVE, on);
        }
    }

    // подпись слота фиксированной ширины, прижата вправо к полю
    private Label slotLabel(String text) {
        Label label = new Label(text);
        label.setFont(sans(11));
        label.getStyleClass().add("slot-label");
        label.setAlignment(Pos.CENTER_RIGHT);
        label.setPrefWidth(px(LABEL_WIDTH));
        label.setMaxWidth(px(LABEL_WIDTH));
        return label;
    }

    // строка элементов; более низкие держатся по середине высоты ряда
    private static HBox row(Node... items) {
        HBox p = new HBox(items);
        p.setAlignment(Pos.CENTER_LEFT);
        return p;
    }

    // столбец: более узкие элементы стоят по центру, как и раньше на BoxLayout; надписи и растянутые линии — слева
    private static VBox column(Node... items) {
        VBox p = new VBox();
        for (Node c : items) {
            boolean wide = c instanceof Label || c instanceof Region r && r.getMaxWidth() == Double.MAX_VALUE;
            if (wide) p.getChildren().add(c);
            else p.getChildren().add(centered(c));
        }
        return p;
    }

    private static HBox centered(Node node) {
        HBox box = new HBox(node);
        box.setAlignment(Pos.CENTER);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    // линия: черта дроби или черта корня, растягивается на ширину столбца
    private Region rule() {
        Region line = new Region();
        line.getStyleClass().add("rule");
        line.setMaxWidth(Double.MAX_VALUE);
        return line;
    }

    // пустышка заданной высоты: приподнимает или опускает слот индекса
    private static Region strut(int height) {
        Region strut = new Region();
        strut.setPrefHeight(height);
        strut.setMinHeight(height);
        strut.setMaxHeight(height);
        return strut;
    }

    // крупный знак блока: √, ∫, скобка
    private Label sign(String text) {
        Label label = new Label(text);
        label.setFont(serif(30, FontPosture.REGULAR));
        return label;
    }

    // мелкий знак между слотами: ^, _, →, lim
    private Label mark(String text) {
        Label label = new Label(text);
        label.setFont(serif(18, FontPosture.ITALIC));
        label.getStyleClass().add("mark");
        return label;
    }

    // --- шрифты и размеры с учётом масштаба ---

    private int px(double value) {
        return (int) Math.round(value * scale);
    }

    private Font mono(double size) {
        return Font.font("Courier New", size * scale);
    }

    private Font sans(double size) {
        return Font.font("Arial", size * scale);
    }

    private Font serif(double size, FontPosture posture) {
        return Font.font("Times New Roman", posture, size * scale);
    }
}
