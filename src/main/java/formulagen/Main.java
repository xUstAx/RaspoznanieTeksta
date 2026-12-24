package formulagen;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

// главное окно генератора формул
//
// слева кнопки для Word и Mathcad, под ними готовая формула и описание (русским
// текстом или компактным синтаксисом), справа лента блоков и та же формула блоками.
// править можно с любой стороны: набор текста перестраивает блоки, а правка блока
// (текст в поле, добавление, удаление) переписывает описание. внизу откат правок и
// помощь, там же шестерёнка с пресетами оформления, в правом углу масштаб (ползунок
// или Ctrl+колесо)
public class Main {

    // описание с которого начинается работа
    private static final String DEFAULT_TEXT =
            "корень третьей степени из x-b в квадрате, это разделить на x-2";

    // кегль описания при масштабе 100%
    private static final int INPUT_SIZE = 16;

    private static final File MODEL_FILE = new File("models", "nn-tagger.zip");

    // окно приложения (нужно для диалогов); в проверках без экрана его нет
    private Stage stage;
    // содержимое окна целиком — корень сцены
    final BorderPane root = new BorderPane();
    final Scene scene;
    final TextArea input = new TextArea();
    // прокрутка описания — её рамка показывает, стоит ли курсор в поле
    ScrollPane inputScroll; // рамка вокруг описания — цветом темы (видна из проверок)
    final Label status = new Label(" ");
    final ComboBox<String> mode = new ComboBox<>(FXCollections.observableArrayList(
            "Синтаксис", "Русский текст", "Нейросеть (эксперимент)"));
    final PreviewPanel preview = new PreviewPanel();
    final BlockPanel blocks = new BlockPanel();
    final Ribbon ribbon = new Ribbon();
    final Button undoBtn = new Button("\u27F2 Отменить");
    final Button redoBtn = new Button("\u27F3 Вернуть");
    // шестерёнка — её рисунок перерисовывается при смене пресета
    final Button gear = new Button();
    final Slider zoomSlider = new Slider(50, 200, 100);
    final Label zoomLabel = new Label("100%");
    // кнопки для Word и Mathcad — над готовой формулой; перестраиваются при смене пресета
    final FlowPane wordBar = new FlowPane();
    private final SplitPane leftSplit;
    private final SplitPane mainSplit;
    // ползунок масштаба выставлен программно — его событие не считается выбором пользователя
    private boolean zoomSyncing;

    // последняя разобранная формула — из текста или из блоков
    private Ast.Row formula;
    // режим в котором получена формула: пользователь мог уже переключить поле режима
    private int parsedMode;
    // история правок — снимки текста с режимом; historyPos — текущее состояние
    private record Snapshot(String text, int mode) {}
    private final List<Snapshot> history = new ArrayList<>();
    private int historyPos;

    // текст переписан программно (правка блоков, откат) — заново его не читать
    private boolean syncing;
    // текст изменён но ещё не перечитан (срабатывает через 400 мс)
    private boolean edited;

    // отложенное обновление (чтоб не пересобирать на каждом символе)
    private final PauseTransition refreshTimer = new PauseTransition(Duration.millis(400));

    private final RuEngine ruEngine = new RuEngine();
    // открытая палитра пресетов — ссылку держим чтоб сборщик мусора не унёс
    private javafx.stage.Popup presets;

    public Main() {
        this(true);
    }

    // neural = false — окно без нейросети (для автоматических проверок): модель не загружается и не обучается
    Main(boolean neural) {
        Theme.onChange(this::themeChanged);
        root.setPadding(new Insets(8));
        leftSplit = new SplitPane(new Titled("Готовая формула", preview), buildInputPanel());
        leftSplit.setOrientation(Orientation.VERTICAL);
        BorderPane leftColumn = new BorderPane(leftSplit, wordBar, null, null, null);
        mainSplit = new SplitPane(leftColumn,
                new BorderPane(new Titled("Формула из блоков", blocks), new Titled("Добавить блок", ribbon), null, null, null));
        root.setCenter(mainSplit);
        root.setBottom(buildBottom());
        // курсор мыши над формулой, описанием или блоками с Ctrl — масштаб
        zoomOnWheel(preview, blocks);
        scene = new Scene(root, 1400, 840);
        scene.getStylesheets().add(css());
        // Ctrl+Z и Ctrl+Y действуют во всём окне: и в описании, и в полях блоков
        bind(KeyCode.Z, this::undo);
        bind(KeyCode.Y, this::redo);
        dividerAt(mainSplit, false, 480);
        dividerAt(leftSplit, true, 230);
        themeChanged();

        mode.getSelectionModel().select(1); // русский текст
        input.setText(DEFAULT_TEXT);
        initInput();
        readText();
        commit();
        updateHistoryButtons();
        setZoom(Theme.zoom(), false);

        if (neural) {
            initNeural(); // загрузить готовую модель или обучить в фоне
        }
    }

    // показывает окно на экране
    void show(Stage stage) {
        this.stage = stage;
        stage.setTitle("Генератор формул для Word");
        stage.setScene(scene);
        stage.show();
    }

    // адрес таблицы стилей окна
    static String css() {
        return Main.class.getResource("app.css").toExternalForm();
    }

    // --- сборка интерфейса ---

    // описание формулы: подпись, переключатель режима и прокручиваемое поле
    private Node buildInputPanel() {
        BorderPane panel = new BorderPane();
        Label caption = new Label("Описание формулы:");
        caption.setTextFill(Theme.fx(Theme.label()));
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox head = new HBox(8, caption, gap, mode);
        head.setPadding(new Insets(0, 0, 4, 0));
        panel.setTop(head);
        input.setPrefRowCount(10);
        input.setWrapText(true);
        inputScroll = new ScrollPane(input);
        inputScroll.setFitToWidth(true); // описание переносится по ширине поля, а не уезжает вбок
        // рамка области описания — одна, у области прокрутки: цветом акцента, пока в поле курсор
        // (как было на Swing; по ней пресеты с разным акцентом видны сразу)
        input.focusedProperty().addListener((o, was, is) -> frameInput(is));
        frameInput(input.isFocused());
        zoomOnWheel(inputScroll);
        panel.setCenter(inputScroll);
        return panel;
    }

    private void frameInput(boolean focused) {
        inputScroll.setStyle("-fx-border-color: " + (focused ? "-focus" : "-border") + ";");
    }

    // снизу — шестерёнка и кнопки слева, масштаб справа; под ними строка состояния
    private Node buildBottom() {
        Button clearBtn = new Button("Очистить");
        Button helpBtn = new Button("Справка…");
        Button trainBtn = new Button("Обучить сеть");
        gear.getStyleClass().add("square");
        gear.setTooltip(new Tooltip("Оформление окна — пресеты темы и цвета"));
        gear.setOnAction(e -> showPresets());
        HBox buttons = new HBox(6, gear, undoBtn, redoBtn, clearBtn, helpBtn, trainBtn);
        buttons.setAlignment(Pos.CENTER_LEFT);
        BorderPane row = new BorderPane(null, null, zoomControl(), null, buttons); // кнопки слева, масштаб справа
        status.setTextFill(Theme.fx(Theme.muted()));
        VBox bottom = new VBox(4, row, status);

        undoBtn.setOnAction(e -> undo());
        redoBtn.setOnAction(e -> redo());
        clearBtn.setOnAction(e -> input.setText(""));
        helpBtn.setOnAction(e -> showHelp());
        trainBtn.setOnAction(e -> retrainNeural());
        return bottom;
    }

    // кнопки для Word и Mathcad — группы ленты: Word, «В рисунок» (PNG и буфер) и Mathcad.
    // Перестраивается при смене пресета (рисунки зависят от цветов темы)
    private void buildWordBar() {
        wordBar.getChildren().clear();
        wordBar.setHgap(10);
        wordBar.setPadding(new Insets(0, 6, 0, 0));
        HBox word = new HBox(2,
                tile(Icons.paste(), "Вставить в Word", () -> {
                    Ast.Row current = currentFormula();
                    String linear = MathMlGen.toLinear(current);
                    WordBridge.copyEquationForWord(MathMlGen.toMathMl(current), linear);
                    say(GOOD, "Готово — в Word нажмите Ctrl+V. Линейная запись: " + linear);
                }),
                tile(Icons.openWord(), "Открыть в Word", () -> {
                    WordBridge.openInWord(MathMlGen.toMathMl(currentFormula()));
                    say(GOOD, "Формула открыта в Word.");
                }),
                tile(Icons.copyText(), "Копировать как текст", () -> {
                    String linear = MathMlGen.toLinear(currentFormula());
                    ImageExport.copyText(linear);
                    say(GOOD, "Скопировано: " + linear);
                }));
        HBox picture = new HBox(2,
                tile(Icons.picture(), "Сохранить PNG", this::savePng),
                tile(Icons.copyPicture(), "Копировать рисунок", () -> {
                    ImageExport.copy(currentFormula());
                    say(GOOD, "Рисунок формулы в буфере обмена — вставьте его в Mathcad или Word (Ctrl+V).");
                }));
        HBox mathcad = new HBox(2,
                tile(Icons.mathcad(), "В Mathcad", () -> {
                    ImageExport.copy(currentFormula());
                    say(GOOD, "Рисунок формулы в буфере обмена — в Mathcad нажмите Ctrl+V." + ImageExport.openMathcad(stage));
                }));
        wordBar.getChildren().addAll(Ribbon.group(word, "Word"), Ribbon.group(picture, "В рисунок"),
                Ribbon.group(mathcad, "Mathcad"));
    }

    // названия групп над готовой формулой — в порядке слева направо
    List<String> wordBarGroups() {
        List<String> names = new ArrayList<>();
        for (Node group : wordBar.getChildren()) {
            if (group instanceof HBox box && box.getChildren().size() > 1
                    && box.getChildren().get(1) instanceof javafx.scene.Group g
                    && g.getChildren().get(0) instanceof Label label) {
                names.add(label.getText());
            }
        }
        return names;
    }

    // плитка над готовой формулой: подпись поуже (56 px) — иначе шесть кнопек не влезают в левую колонку
    private TileButton tile(Icons.Picture icon, String caption, Action action) {
        return new TileButton(icon, caption, 56, () -> runSafely(action), null);
    }

    // ползунок масштаба в правом нижнем углу: − … + и проценты
    private Node zoomControl() {
        HBox zoom = new HBox(2);
        zoom.setAlignment(Pos.CENTER_LEFT);
        Button out = new Button("\u2212");
        Button in = new Button("+");
        for (Button button : new Button[]{out, in}) {
            button.getStyleClass().add("small");
            button.setTooltip(new Tooltip(button == out ? "Отдалить" : "Приблизить"));
            button.setFocusTraversable(false); // курсор остаётся в поле формулы
        }
        out.setOnAction(e -> setZoom(Theme.zoom() - 0.1, true));
        in.setOnAction(e -> setZoom(Theme.zoom() + 0.1, true));

        zoomSlider.setMajorTickUnit(50);
        zoomSlider.setMinorTickCount(4);
        zoomSlider.setSnapToTicks(true);
        zoomSlider.setPrefWidth(140);
        zoomSlider.setTooltip(new Tooltip("Масштаб формулы, блоков и описания"));
        zoomSlider.valueProperty().addListener((o, was, is) -> {
            if (!zoomSyncing) setZoom(is.doubleValue() / 100d, true); // двигает пользователь
        });
        zoomLabel.setPrefWidth(48);
        zoomLabel.setAlignment(Pos.CENTER);
        zoomLabel.setTooltip(new Tooltip("Щелчок — вернуть 100%"));
        zoomLabel.setCursor(javafx.scene.Cursor.HAND);
        zoomLabel.setOnMouseClicked(e -> setZoom(1, true));
        // дорожку красим сами — она появляется вместе с кожухом ползунка
        zoomSlider.skinProperty().addListener((o, was, is) -> paintTrack());
        zoomSlider.valueProperty().addListener((o, was, is) -> paintTrack());
        zoom.getChildren().addAll(out, zoomSlider, in, zoomLabel);
        return zoom;
    }

    // дорожка ползунка как на Swing: от начала до бегунка — цвет акцента, дальше — серая.
    // Долю акцента может посчитать только код, поэтому стиль пишется прямо на узел дорожки
    private void paintTrack() {
        Node track = zoomSlider.lookup(".track");
        if (track == null) return;
        double part = (zoomSlider.getValue() - zoomSlider.getMin()) / (zoomSlider.getMax() - zoomSlider.getMin());
        long percent = Math.round(part * 100);
        track.setStyle("-fx-background-color: linear-gradient(to right, -slider-thumb 0%, -slider-thumb " + percent
                + "%, -slider-track " + percent + "%, -slider-track 100%);");
    }

    // стиль дорожки ползунка (для проверок: где кончается акцент)
    String trackStyle() {
        Node track = zoomSlider.lookup(".track");
        return track == null ? "" : track.getStyle();
    }

    // Ctrl+колесо над формулой, описанием или блоками — масштаб: на шаг колеса 10%
    private void zoomOnWheel(Node... nodes) {
        for (Node node : nodes) {
            // фильтр стоит на самой панели: с Ctrl событие гаснет тут и до прокрутки не доходит
            node.addEventFilter(ScrollEvent.SCROLL, e -> {
                if (e.isControlDown()) {
                    e.consume();
                    zoomStep(e.getDeltaY() < 0 ? 1 : -1);
                }
            });
        }
    }

    // шаг масштаба колесом: вверх — приблизить на 10%, вниз — отдалить
    private void zoomStep(int rotation) {
        setZoom((Math.round(Theme.zoom() * 10) - rotation) / 10d, true);
    }

    // масштаб формулы, блоков и описания (1 — 100%); save — запомнить выбор
    void setZoom(double value, boolean save) {
        double zoom = Theme.setZoom(value, save);
        // ползунок выставляется программно — это не выбор пользователя, и запоминать его не нужно
        zoomSyncing = true;
        try {
            zoomSlider.setValue((int) Math.round(zoom * 100));
        } finally {
            zoomSyncing = false;
        }
        zoomLabel.setText(Math.round(zoom * 100) + "%");
        preview.setScale(zoom);
        blocks.setScale(zoom);
        input.setFont(Font.font("Arial", INPUT_SIZE * zoom));
    }

    // палитра пресетов у шестерёнки: светлые и тёмные темы с акцентным цветом; текущий отмечен галочкой
    private void showPresets() {
        if (stage == null || !stage.isShowing()) return;
        HBox panel = new HBox(2);
        javafx.stage.Popup popup = Ribbon.popup(panel);
        for (Theme.Preset preset : Theme.PRESETS) {
            boolean current = preset.equals(Theme.current());
            TileButton chip = new TileButton(Icons.swatch(preset, 24), (current ? "✓ " : "") + preset.name(),
                    () -> {
                        popup.hide();
                        Theme.apply(preset, true);
                    });
            Tooltip.install(chip, new Tooltip(current ? "Текущее оформление" : "Применить оформление «" + preset.name() + "»"));
            panel.getChildren().add(chip);
        }
        presets = popup; // ссылку держим пока палитра открыта
        Ribbon.showPopup(popup, gear, false);
    }

    // пресет сменился: рисунки кнопок и цвета панелей берутся из новой темы
    private void themeChanged() {
        root.setStyle(Theme.style());
        buildWordBar();
        gear.setGraphic(Icons.gear(16).view());
        ribbon.rebuild();
        blocks.refreshTheme();
        preview.refreshTheme();
        paintTrack(); // акцент на дорожке — из новой темы
        frameInput(input.isFocused());
    }

    // разделитель встаёт на pixels от края при первой раскладке, дальше его двигает пользователь
    private static void dividerAt(SplitPane split, boolean vertical, double pixels) {
        ObservableValue<Number> size = vertical ? split.heightProperty() : split.widthProperty();
        ChangeListener<Number> once = new ChangeListener<>() {
            @Override
            public void changed(ObservableValue<? extends Number> o, Number was, Number now) {
                if (now.doubleValue() <= 0) return;
                size.removeListener(this);
                split.setDividerPositions(pixels / now.doubleValue());
            }
        };
        size.addListener(once);
    }

    private void initInput() {
        refreshTimer.setOnFinished(e -> {
            readText();
            commit();
        });
        input.textProperty().addListener((o, was, is) -> typed());
        // смена режима переводит описание на язык нового режима — формула и блоки не меняются
        mode.getSelectionModel().selectedIndexProperty().addListener((o, was, is) -> {
            if (!syncing) switchMode();
        });
        // правка блока или выбор на ленте переписывает описание
        blocks.onChange(this::readBlocks);
        ribbon.onInsert(blocks::insert);
    }

    // пользователь печатает: запоминаем что текст меняли и откладываем разбор на 400 мс
    private void typed() {
        if (syncing) return; // программная запись не считается правкой пользователя
        edited = true;
        refreshTimer.playFromStart();
    }

    // ускорение на всю сцену (например Ctrl+Z)
    private void bind(KeyCode key, Runnable action) {
        scene.getAccelerators().put(new KeyCodeCombination(key, KeyCombination.SHORTCUT_DOWN), action);
    }

    // панель с заголовком как раньше в Swing: рамка 1 px, название слева над содержимым
    private static final class Titled extends BorderPane {
        private final Label title = new Label();

        Titled(String text, Node content) {
            getStyleClass().add("titled");
            title.setText(text);
            title.getStyleClass().add("title");
            title.setManaged(false);
            setCenter(content);
            getChildren().add(title);
        }

        @Override
        protected void layoutChildren() {
            super.layoutChildren();
            title.relocate(10, 0);
        }
    }

    // --- текст -> формула и блоки ---

    // текст описания изменился: разбираем заново, обновляем формулу и блоки
    private void readText() {
        if (syncing) return;
        edited = false;
        parsedMode = modeIndex();
        try {
            Ast.Row parsed = parseText();
            show(parsed);
            blocks.showFormula(parsed);
            List<String> skipped = skippedWords();
            if (russianInSyntaxMode()) {
                say(WARN, "Похоже на русский текст: переключите режим на «Русский текст».");
            } else if (skipped.isEmpty()) {
                say(Theme.fx(Theme.muted()), "Разобрано.");
            } else {
                say(WARN, "Незнакомые слова пропущены: " + quoted(skipped)
                        + " — формула собрана без них. Перефразируйте или включите режим «Нейросеть».");
            }
        } catch (Exception ex) {
            formula = null;
            if (input.getText().isBlank()) {
                preview.clear();
                say(Theme.fx(Theme.muted()), "Формула пуста: напишите описание слева или добавьте блок с ленты справа.");
            } else {
                preview.markStale();
                say(BAD, "Не разобрано: " + ex.getMessage()
                        + (russianInSyntaxMode() ? " — похоже на русский текст: переключите режим на «Русский текст»." : ""));
            }
        }
    }

    // незнакомые слова последнего разбора (есть только у русского текста)
    private List<String> skippedWords() {
        return modeIndex() == 0 ? List.of() : ruEngine.skippedWords();
    }

    // русские слова в режиме «Синтаксис»: парсер разберёт их в бессмысленное произведение букв
    private boolean russianInSyntaxMode() {
        return modeIndex() == 0
                && input.getText().chars().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.CYRILLIC);
    }

    // пользователь переключил режим: описание переводится на язык нового режима, формула та же
    private void switchMode() {
        if (syncing) return;
        int target = modeIndex();
        refreshTimer.stop();
        if (formula != null && edited) {
            // после правки текст ещё не перечитан — разбираем его в прежнем режиме
            selectMode(parsedMode);
            readText();
            selectMode(target);
        }
        if (formula == null) {
            readText(); // переводить нечего — тот же текст разбирается в новом режиме
            return;
        }
        write(describe(formula));
        commit();
        parsedMode = target;
        say(Theme.fx(Theme.muted()), "Разобрано.");
    }

    // переключает режим программно — без перевода описания
    private void selectMode(int index) {
        syncing = true;
        try {
            mode.getSelectionModel().select(index);
        } finally {
            syncing = false;
        }
    }

    private int modeIndex() {
        return mode.getSelectionModel().getSelectedIndex();
    }

    // блоки изменились: собираем формулу из них и переписываем текст описания
    private void readBlocks() {
        if (syncing) return;
        try {
            Ast.Row built = blocks.formula();
            show(built);
            String text = describe(built);
            if (!text.equals(input.getText())) write(text);
            commit();
            updateHistoryButtons();
            parsedMode = modeIndex();
            say(Theme.fx(Theme.muted()), "Разобрано.");
        } catch (Exception ex) {
            formula = null;
            preview.markStale();
            say(BAD, "Не разобрано: " + ex.getMessage());
        }
    }

    private Ast.Row parseText() {
        String text = input.getText().trim();
        return switch (modeIndex()) {
            case 0 -> FormulaGenerator.parse(text);
            case 1 -> {
                ruEngine.setUseNn(false);
                yield ruEngine.parse(text);
            }
            default -> {
                ruEngine.setUseNn(true);
                yield ruEngine.parse(text);
            }
        };
    }

    // формула → текст описания на языке текущего режима
    private String describe(Ast.Row built) {
        return modeIndex() == 0 ? SynGen.toSyntax(built) : RuGen.toRussian(built);
    }

    private void show(Ast.Row built) {
        formula = built;
        preview.showFormula(built, MathMlGen.toLinear(built));
    }

    // переписывает текст описания программно: отложенный разбор не запускается
    private void write(String text) {
        refreshTimer.stop();
        syncing = true;
        try {
            input.setText(text);
        } finally {
            syncing = false;
        }
    }

    // последняя разобранная формула — то что уйдёт в Word, в PNG и в Mathcad
    private Ast.Row currentFormula() {
        if (formula == null) {
            throw new FormulaException("формула не разобрана — исправьте описание или блоки");
        }
        if (Ast.isBlank(formula)) {
            throw new FormulaException("формула пуста — добавьте блок с ленты или напишите описание");
        }
        return formula;
    }

    // последняя разобранная формула или null (для проверок)
    Ast.Row formulaOrNull() {
        return formula;
    }

    // --- сохранение в PNG и Mathcad ---

    // спрашивает файл и записывает туда рисунок формулы
    private void savePng() throws Exception {
        Ast.Row current = currentFormula();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Сохранить формулу в PNG");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Рисунок PNG", "*.png"));
        chooser.setInitialFileName("формула.png");
        File file = chooser.showSaveDialog(stage);
        if (file == null) return;
        if (!file.getName().toLowerCase().endsWith(".png")) {
            file = new File(file.getParentFile(), file.getName() + ".png");
        }
        ImageExport.savePng(current, file);
        say(GOOD, "Сохранено: " + file.getPath());
    }

    // --- откат и возврат: история — снимки текста описания ---

    // запоминает текущий текст как последнее состояние истории
    private void commit() {
        Snapshot snap = new Snapshot(input.getText(), modeIndex());
        if (historyPos == history.size() - 1 && snap.equals(history.get(historyPos))) return;
        if (historyPos < history.size() - 1) history.subList(historyPos + 1, history.size()).clear();
        history.add(snap);
        historyPos = history.size() - 1;
        updateHistoryButtons();
    }

    private void undo() {
        if (historyPos <= 0) return;
        historyPos--;
        restore();
    }

    private void redo() {
        if (historyPos >= history.size() - 1) return;
        historyPos++;
        restore();
    }

    // восстанавливает текст и режим из истории и заново собирает по ним формулу и блоки
    private void restore() {
        Snapshot snap = history.get(historyPos);
        selectMode(snap.mode());
        write(snap.text());
        readText();
        updateHistoryButtons();
    }

    private void updateHistoryButtons() {
        undoBtn.setDisable(historyPos <= 0);
        redoBtn.setDisable(historyPos >= history.size() - 1);
    }

    // --- нейросеть ---

    private void initNeural() {
        if (MODEL_FILE.isFile()) {
            try {
                ruEngine.loadNn(MODEL_FILE);
                say(GOOD, "Нейросеть загружена: " + MODEL_FILE.getPath());
                return;
            } catch (Exception e) {
                status.setText("Модель не загрузилась, будет обучена заново");
            }
        }
        retrainNeural();
    }

    // обучение в фоновом потоке, чтоб не подвешивать интерфейс
    private void retrainNeural() {
        File dir = MODEL_FILE.getParentFile();
        if (dir != null) {
            dir.mkdirs();
        }
        say(Theme.fx(Theme.muted()), "Обучение нейросети (2 000 описаний, фон)…");
        Task<Double> train = new Task<>() {
            @Override
            protected Double call() throws Exception {
                DatasetGen gen = new DatasetGen(System.currentTimeMillis());
                return ruEngine.trainNn(gen.generate(2000), 15, MODEL_FILE);
            }
        };
        train.setOnSucceeded(e -> say(GOOD, "Нейросеть обучена (ошибка " + String.format("%.4f", train.getValue())
                + "), модель: " + MODEL_FILE.getPath()));
        train.setOnFailed(e -> say(BAD, "Ошибка: " + train.getException()));
        Thread thread = new Thread(train, "обучение сети");
        thread.setDaemon(true);
        thread.start();
    }

    // --- служебное ---

    // цвета строки состояния: зелёный — всё хорошо, оранжевый — предупреждение, красный — ошибка; серый — тихое «Разобрано» (из темы)
    private static final Color GOOD = Color.web("#006E00");
    private static final Color WARN = Color.web("#965000");
    private static final Color BAD = Color.web("#AA0000");

    private interface Action {
        void run() throws Exception;
    }

    private void runSafely(Action action) {
        try {
            action.run();
        } catch (Exception ex) {
            say(BAD, "Ошибка: " + ex.getMessage());
        }
    }

    private void say(Color color, String message) {
        status.setTextFill(color);
        status.setText(message);
    }

    // «слово», «другое» — список слов в кавычках через запятую
    private static String quoted(List<String> words) {
        return words.stream().map(word -> "«" + word + "»").collect(java.util.stream.Collectors.joining(", "));
    }

    // окно справки: белый лист с полями, текст занимает всё окно и прокручивается сам
    // (раньше лежал маленьким кусочком в углу пустой области прокрутки). ширина — по
    // самой длинной строке, чтоб справа не оставалось пустого поля
    private void showHelp() {
        if (stage == null || !stage.isShowing()) return;
        Font font = Font.font("Courier New", 13);
        TextArea area = new TextArea(HELP);
        area.setEditable(false);
        area.getStyleClass().add("help");
        area.setStyle(Theme.style()); // чтоб работали цвета полосы прокрутки из app.css
        area.setFont(font);
        int longest = HELP.lines().mapToInt(String::length).max().orElse(60);
        javafx.scene.text.Text probe = new javafx.scene.text.Text("0".repeat(longest));
        probe.setFont(font);
        double width = Math.ceil(probe.getLayoutBounds().getWidth()) + 70; // поля и полоса прокрутки
        double height = 720;
        Scene page = new Scene(area, width, height);
        page.getStylesheets().add(css());
        Stage dialog = new Stage();
        dialog.initOwner(stage);
        dialog.setTitle("Справка");
        dialog.setScene(page);
        dialog.setX(stage.getX() + (stage.getWidth() - width) / 2);
        dialog.setY(stage.getY() + (stage.getHeight() - height) / 2);
        dialog.show();
    }

    private static final String HELP = """
            ОДНА ФОРМУЛА — ТРИ ПРЕДСТАВЛЕНИЯ

            1. ОПИСАНИЕ СЛЕВА СНИЗУ — текст, из которого собирается формула.
               Смена режима переводит готовое описание на язык нового
               режима — формула и блоки остаются те же.
               Синтаксис — компактная запись:
                  Дробь            a/b  или  frac{a}{b}
                  Степень/индекс   x^2,  x_{i+1},  x_1^2
                  Корень           sqrt{x},  root{3}{x}
                  Интеграл         int_0^1 x^2 dx  (iint, iiint, oint, oiint)
                  Сумма            sum_{i=1}^{n} i^2   (prod, coprod, bigcup)
                  Предел           lim_{x to 0} sin(x)/x   (max_, min_, sup_, inf_)
                  Скобки           (x), [x], abs{x}, norm{x}, floor{x}, ceil{x}
                  Значки над буквой bar, vec, hat, tilde, dot, ddot, acute, breve …
                  Матрица          pmatrix{a, b; c, d}   (запятая — клетки, ; — строки)
                  Система          cases{x + y = 3; x - y = 1}
                                   (bcases — совокупность, с квадратной скобкой)
                  Факториал        n!,  (x + 1)!,  frac{n!}{k!}
                  Производная      f'(x),  f''(x)  — штрих после выражения; то же
                                   словами x^{prime}, f^{prime prime}
                  Греческие, функции, символы — по именам (alpha, sin, infty, pm, le …)
               Русский текст — описание словами. Незнакомое слово пропускается,
               и строка статуса предупреждает об этом; режим «Нейросеть»
               угадывает роль таких слов сам:
                  «интеграл от нуля до единицы от икс в квадрате»
                  «дробь числитель икс плюс один знаменатель икс минус один»
                  «корень третьей степени из икс», «икс в квадрате»
                  «предел синус от икс делить на икс при икс стремится к нулю»
                  «матрица (а, бэ; це, дэ)», «определитель (а, бэ; це, дэ)»
                  «система уравнений (икс плюс игрек равно три; икс минус игрек
                  равно один)», «совокупность (икс равно один; игрек равно два)»
                  «эн факториал», «эф штрих от икс», «эф двойной штрих»
                  «норма вектора а», «пол от икс», «икс с двумя точками»
               Буквы и цифры можно писать прямо: «x-2», «корень из 2x», «минус 4ac».
               Запятая или слово «это» заканчивает аргумент конструкции:
                  «корень из икс в квадрате, это разделить на икс минус два»
                  →  (корень из икс в квадрате) / (икс − два)

            2. ЛЕНТА СПРАВА СВЕРХУ — как в Word: «Символы» и «Структуры».
               На каждой плитке структура нарисована. Щелчок по рисунку
               добавляет основной вид группы; стрелка в углу плитки
               открывает все её виды. Частые символы стоят сеткой,
               остальные — за кнопкой «Ещё».
               Новый блок попадает в поле, где стоит курсор, а непустой
               текст этого поля переходит внутрь блока (набрали «икс»,
               добавили «Степень» — икс окажется в основании).
               Факториал — в группе «Оператор», производная — в «Индекс»,
               система уравнений — в «Скобка».

            3. БЛОКИ СПРАВА — та же формула в виде блоков с местами для
               букв и цифр.
               • буквы и цифры вписываются прямо в поля блоков; у функции
                 отдельные поля — имя, основание и аргумент; клетки матрицы
                 и строки системы — такие же поля, в них можно и перетащить
                 блок;
               • готовый блок перетаскивается мышью за шапку — внутри
                 формулы или в другое поле (из числителя в знаменатель,
                 под корень, в показатель); интеграл, сумма и предел всегда
                 встают в конец поля: всё, что после них, — их выражение;
               • «×» в шапке удаляет блок.
               Любая правка блока сразу меняет готовую формулу и описание.

            4. ГОТОВАЯ ФОРМУЛА СЛЕВА СВЕРХУ — то, что уйдёт в Word.
               Пока описание не разбирается, формула остаётся бледной.

            КНОПКИ
               Над готовой формулой три группы:
                 Word
                   Вставить в Word — формула в буфер обмена; в Word Ctrl+V
                   Открыть в Word — новый документ с формулой
                   Копировать как текст — линейная запись формулы
                 В рисунок
                   Сохранить PNG — рисунок формулы в файл (для Mathcad:
                                  Вставка → Рисунок или перетащить файл)
                   Копировать рисунок — формула картинкой в буфер; в Mathcad,
                                      Word или презентацию — Ctrl+V
                 Mathcad
                   В Mathcad — рисунок в буфер и запуск самой программы
               Внизу окна:
                 ⟲ Отменить / ⟳ Вернуть (Ctrl+Z / Ctrl+Y) — откат и возврат
                 правок текста и блоков
                 Очистить — убрать формулу
                 Справка… — это окно
                 Обучить сеть — заново обучить нейросеть (об этом ниже)
                 Шестерёнка — оформление окна: светлые и тёмные пресеты
                 с акцентным цветом; выбор запоминается

            МАСШТАБ
               Ctrl+колесо над формулой, описанием или блоками —
               приблизить и отдалить; то же — ползунок в правом нижнем
               углу окна и кнопки «−» и «+» рядом с ним (щелчок по
               процентам возвращает 100%).

            НЕЙРОСЕТЬ И КНОПКА «ОБУЧИТЬ СЕТЬ»
               Нейросеть помогает разбирать русский текст: она читает
               фразу и для каждого слова угадывает его роль — число,
               переменная, функция, «степень», «от», «до» и так далее.
               Сеть рекуррентная (LSTM, 64 ячейки), библиотека DL4J.
               Кто что делает в режимах:
                 «Синтаксис» — сеть не участвует, работают строгие
                   правила разбора;
                 «Русский текст» — только словарь; слова, которого в нём
                   нет, пропускаются, и строка состояния предупреждает;
                 «Нейросеть (эксперимент)» — знакомые слова по-прежнему
                   берёт словарь, а роль незнакомых угадывает сеть.
               Чему учат: программа сама сочиняет 2 000 описаний по
               шаблонам (дроби, корни, степени, интегралы, суммы и
               пределы) и 15 раз прогоняет их через сеть, подстраивая
               веса. Одна эпоха — около 20 секунд, всё обучение минут
               пять.
               Кнопка «Обучить сеть» запускает это обучение заново, в
               фоновом потоке — окно всё это время работает. Примеры
               каждый раз новые (случайное зерно — текущее время), так
               что результат чуть отличается от прошлого. Готовая модель
               сохраняется в файл models/nn-tagger.zip; его можно
               перенести на другой компьютер вместе с программой.
               При старте то же обучение запускается само, если файла
               модели нет или он повреждён; если модель на месте, она
               просто загружается.
               Честное предупреждение: на обычной речи, где слова стоят
               не как в шаблонах, сеть ошибается — роль слова угадывает
               примерно в двух случаях из трёх, и формула тогда выходит
               неверная. Словарь надёжнее, сеть остаётся запасным
               вариантом для незнакомых слов.
            """;

    // --- запуск ---

    // точка входа JavaFX: собирает окно в потоке JavaFX и показывает его
    public static final class App extends Application {
        @Override
        public void start(Stage stage) {
            new Main().show(stage);
        }
    }

    public static void main(String[] args) {
        // AWT нужен рисунку формулы (JLatexMath) и буферу обмена для Word.
        // Запускаем его раньше JavaFX — так надёжнее, оба тулкита потом живут в одном процессе.
        java.awt.Toolkit.getDefaultToolkit();
        Application.launch(App.class, args);
    }
}
