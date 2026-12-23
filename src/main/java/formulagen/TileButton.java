package formulagen;

import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

// кнопка в стиле ленты Office: рисунок сверху, подпись снизу (в две строки),
// при наведении светлая подложка. у кнопки со списком вариантов в правом нижнем
// углу стрелка: щелчок по рисунку делает основное действие, щелчок по углу
// открывает список
final class TileButton extends VBox {

    // ширина полосы стрелки в правом нижнем углу
    private static final int ARROW_AREA = 14;
    // более широкая подпись переносится по словам
    private static final int CAPTION_WIDTH = 70;
    private static final PseudoClass PRESSED = PseudoClass.getPseudoClass("pressed");

    private final Runnable action;
    // открывает список вариантов у этой кнопки; null — списка нет
    private final Consumer<TileButton> menu;
    private final Label caption;
    private final StackPane arrow;

    TileButton(Icons.Picture icon, String text, Runnable action) {
        this(icon, text, CAPTION_WIDTH, action, null);
    }

    TileButton(Icons.Picture icon, String text, Runnable action, Consumer<TileButton> menu) {
        this(icon, text, CAPTION_WIDTH, action, menu);
    }

    // limit — какой может быть строка подписи, шире она переносится. плитка не шире самой длинной строки
    TileButton(Icons.Picture icon, String text, double limit, Runnable action, Consumer<TileButton> menu) {
        getStyleClass().add("tile");
        setAlignment(Pos.CENTER);
        this.action = action;
        this.menu = menu;
        // размеры задаём здесь а не в app.css: высоту плиток сверяем ещё до того как стили дойдут до окна
        setPadding(new Insets(5, 4, 5, 4));
        Font font = Font.font(Theme.UI_FONT.getFamily(), Icons.SMALL);
        caption = new Label(String.join("\n", wrap(text, font, limit)));
        caption.getStyleClass().add("caption");
        caption.setFont(font);
        caption.setTextAlignment(TextAlignment.CENTER);
        caption.setAlignment(Pos.CENTER);
        caption.setPadding(new Insets(3, 0, 0, 0));
        getChildren().addAll(icon.view(), caption);
        if (menu != null) {
            // стрелка лежит поверх кнопки и в раскладке не участвует
            arrow = Icons.arrow().view();
            arrow.setManaged(false);
            getChildren().add(arrow);
        } else {
            arrow = null;
        }
        setFocusTraversable(false); // курсор остаётся в поле формулы
        setCursor(Cursor.HAND);
        setOnMousePressed(e -> {
            if (e.isPrimaryButtonDown()) pseudoClassStateChanged(PRESSED, true);
        });
        setOnMouseReleased(e -> pseudoClassStateChanged(PRESSED, false));
        setOnMouseExited(e -> pseudoClassStateChanged(PRESSED, false));
        setOnMouseClicked(e -> {
            if (menu != null && e.getX() >= getWidth() - ARROW_AREA) openMenu();
            else doClick();
        });
    }

    // основное действие кнопки
    void doClick() {
        action.run();
    }

    // список вариантов под кнопкой
    void openMenu() {
        if (menu != null) menu.accept(this);
    }

    // есть ли у кнопки список вариантов
    boolean hasMenu() {
        return menu != null;
    }

    // минимальная высота: в ряду все кнопки одинаковые, а рисунки на одной линии
    void heightAtLeast(int height) {
        setMinHeight(height);
    }

    // подпись кнопки
    String caption() {
        return String.join(" ", caption.getText().split("\n"));
    }

    // строки подписи: слова переносятся пока строка не шире limit
    static List<String> wrap(String text, Font font, double limit) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            if (!line.isEmpty() && width(line + " " + word, font) > limit) {
                lines.add(line);
                line = word;
            } else {
                line = line + (line.isEmpty() ? "" : " ") + word;
            }
        }
        lines.add(line);
        return lines;
    }

    // ширина строки этим шрифтом
    static double width(String line, Font font) {
        Text text = new Text(line);
        text.setFont(font);
        return text.getLayoutBounds().getWidth();
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        if (arrow != null) arrow.relocate(getWidth() - ARROW_AREA + 4, getHeight() - 9);
    }
}
