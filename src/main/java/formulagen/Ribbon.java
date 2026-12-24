package formulagen;

import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

// лента блоков — как вкладка «Уравнение» в Word: группы «Символы» и «Структуры».
// На каждой плитке структура нарисована (JLatexMath); щелчок по рисунку добавляет
// основной вид группы, стрелка в углу открывает все виды. частые символы стоят
// сеткой, остальные за кнопкой «Ещё»
public class Ribbon extends FlowPane {

    // рамка рисунка структуры: одна для всех плиток, чтоб рисунки встали в ряд
    private static final int ICON_WIDTH = 44;
    private static final int ICON_HEIGHT = 36;
    private static final float ICON_SIZE = 13f;
    // матрица на плитке рисуется мельче: три строки клеток не поместились бы в рамку
    private static final float MATRIX_ICON_SIZE = 11f;
    private static final int SYMBOL_BOX = 26;
    private static final int COLUMNS_IN_MORE = 11;

    private final List<Consumer<Block.Template>> listeners = new ArrayList<>();
    // плитки групп в порядке ленты
    private final Map<String, TileButton> tiles = new LinkedHashMap<>();
    // открытый сейчас список; ссылку держим чтоб сборщик мусора не унёс
    private javafx.stage.Popup open;

    public Ribbon() {
        getStyleClass().add("ribbon");
        rebuild();
    }

    // слушатель: на ленте выбрали блок или символ
    public void onInsert(Consumer<Block.Template> listener) {
        listeners.add(listener);
    }

    // перестраивает ленту — рисунки и цвета берутся из текущей темы
    void rebuild() {
        getChildren().clear();
        tiles.clear();
        getChildren().addAll(group(symbols(), "Символы"), group(structures(), "Структуры"));
    }

    private void insert(Block.Template template) {
        for (Consumer<Block.Template> listener : listeners) listener.accept(template);
    }

    // рисунок структуры по шаблону — в общей рамке
    private static Icons.Picture picture(Block.Template template, float size) {
        float at = template.kind() == Block.Kind.MATRIX || template.kind() == Block.Kind.CASES
                ? Math.min(size, MATRIX_ICON_SIZE) : size;
        return Icons.tex(template.icon(), at).box(ICON_WIDTH, ICON_HEIGHT);
    }

    // группа ленты: содержимое и название повёрнутое вдоль правого края
    static HBox group(Node content, String title) {
        Label label = new Label(title);
        label.getStyleClass().add("vlabel");
        label.setRotate(-90);
        return new HBox(8, content, new Group(label));
    }

    // плитки структур — по одной на группу, все одной высоты
    private HBox structures() {
        HBox row = new HBox();
        int height = 0;
        for (String group : Block.GROUPS) {
            List<Block.Template> templates = templatesOf(group);
            Block.Template main = templates.get(0);
            if (!row.getChildren().isEmpty()) {
                row.getChildren().addAll(strut(2), separator(), strut(2));
            }
            TileButton tile = new TileButton(picture(main, ICON_SIZE), group, () -> insert(main),
                    button -> show(variants(templates), button));
            Tooltip.install(tile, new Tooltip("Добавить: " + main.label() + ". Стрелка в углу — все виды группы"));
            tiles.put(group, tile);
            row.getChildren().add(tile);
            // высоту считаем при своей ширине плитки: подпись в ней переносится на две строки
            height = Math.max(height, (int) Math.ceil(tile.prefHeight(tile.prefWidth(-1))));
        }
        for (TileButton tile : tiles.values()) tile.heightAtLeast(height);
        return row;
    }

    private static List<Block.Template> templatesOf(String group) {
        return Block.TEMPLATES.stream().filter(t -> t.group().equals(group)).toList();
    }

    // символы: сетка частых знаков и кнопка «Ещё»
    private HBox symbols() {
        GridPane grid = new GridPane();
        grid.setHgap(2);
        grid.setVgap(2);
        List<Block.Template> common = Block.SYMBOLS_ON_RIBBON;
        for (int i = 0; i < common.size(); i++) grid.add(symbol(common.get(i)), i % 3, i / 3);
        TileButton[] more = new TileButton[1];
        more[0] = new TileButton(Icons.more().box(SYMBOL_BOX, SYMBOL_BOX), "Ещё",
                () -> show(moreSymbols(), more[0]));
        Tooltip.install(more[0], new Tooltip("Все символы: знаки, греческие буквы, функции"));
        return new HBox(grid, more[0]);
    }

    // кнопка одного символа — только рисунок, название в подсказке. рамка на 2 px уже кнопки:
    // ещё по пикселю с краёв занимает рамка кнопки
    private Button symbol(Block.Template template) {
        Button button = new Button();
        button.setGraphic(Icons.tex(template.icon(), 15f).box(SYMBOL_BOX - 2, SYMBOL_BOX - 2).view());
        button.getStyleClass().add("symbol");
        button.setTooltip(new Tooltip(template.label()));
        button.setFocusTraversable(false); // курсор остаётся в поле формулы
        button.setOnAction(e -> insert(template));
        return button;
    }

    // список видов одной группы: рисунок и название у каждого
    private javafx.stage.Popup variants(List<Block.Template> templates) {
        VBox list = new VBox();
        for (Block.Template template : templates) {
            list.getChildren().add(menuRow(picture(template, ICON_SIZE).box(40, 26).view(), template.label(), template));
        }
        return popup(list);
    }

    // все остальные символы разделами: знаки, греческие буквы, функции
    private javafx.stage.Popup moreSymbols() {
        VBox list = new VBox();
        GridPane grid = null;
        String section = null;
        for (Block.Template template : Block.MORE_SYMBOLS) {
            if (!template.group().equals(section)) {
                section = template.group();
                Label heading = new Label(section);
                heading.getStyleClass().add("heading");
                list.getChildren().add(heading);
                grid = new GridPane();
                grid.setHgap(2);
                grid.setVgap(2);
                list.getChildren().add(grid);
            }
            int at = grid.getChildren().size();
            grid.add(symbol(template), at % COLUMNS_IN_MORE, at / COLUMNS_IN_MORE);
        }
        return popup(list);
    }

    private Node menuRow(Node picture, String text, Block.Template template) {
        Label label = new Label(text);
        HBox row = new HBox(6, picture, label);
        row.getStyleClass().add("menu-row");
        row.setOnMouseClicked(e -> {
            open.hide();
            insert(template);
        });
        return row;
    }

    // всплывающий список с общим оформлением: панель с рамкой, цвета текущей темы
    static javafx.stage.Popup popup(Node content) {
        StackPane panel = new StackPane(content);
        panel.getStyleClass().addAll("root", "popup-panel");
        panel.setStyle(Theme.style());
        panel.getStylesheets().add(Main.css());
        javafx.stage.Popup popup = new javafx.stage.Popup();
        popup.getContent().add(panel);
        popup.setAutoHide(true);
        popup.setHideOnEscape(true);
        return popup;
    }

    private void show(javafx.stage.Popup popup, TileButton owner) {
        if (open != null && open != popup) open.hide();
        open = popup;
        showPopup(popup, owner, true);
    }

    // показывает всплывающее окно у узла: под ним (списки) или над ним (палитра
    // у шестерёнки). У popup.show координаты экранные, так что сначала выясняем
    // где на экране сам узел. высоту окна узнаём только после показа (стили
    // доходят до него не раньше) — поэтому окно над узлом сразу сдвигаем повыше
    static void showPopup(javafx.stage.Popup popup, Node owner, boolean below) {
        Bounds onScreen = owner.localToScreen(owner.getBoundsInLocal());
        Point2D at = anchorFor(onScreen, popup.getHeight(), below); // до показа высота окна ещё неизвестна
        popup.show(owner, at.getX(), at.getY());
        popup.setY(anchorFor(onScreen, popup.getHeight(), below).getY()); // теперь известна — окно над узлом поднимаем
    }

    // где поставить левый верхний угол всплывающего окна высотой height: узел на экране занимает onScreen
    static Point2D anchorFor(Bounds onScreen, double height, boolean below) {
        return new Point2D(onScreen.getMinX(), below ? onScreen.getMaxY() - 1 : onScreen.getMinY() - height - 2);
    }

    private static Region strut(int width) {
        Region strut = new Region();
        strut.setPrefWidth(width);
        strut.setMinWidth(width);
        strut.setMaxWidth(width);
        return strut;
    }

    private static Region separator() {
        Region line = new Region();
        line.getStyleClass().add("ribbon-separator");
        return line;
    }

    // --- проверка без экрана ---

    // плитка группы структур
    TileButton tile(String group) {
        return tiles.get(group);
    }

    // названия групп с плитками — в порядке ленты
    List<String> tileGroups() {
        return new ArrayList<>(tiles.keySet());
    }
}
