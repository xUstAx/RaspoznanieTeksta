package formulagen;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import javax.swing.JViewport;
import java.awt.event.MouseWheelEvent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Главное окно генератора формул.
 *
 * Слева — кнопки для Word, под ними готовая формула и описание (русским
 * текстом или компактным синтаксисом); справа — лента блоков и та же формула
 * в виде блоков. Формулу можно править с любой стороны: набор текста
 * перестраивает блоки, правка блока (текст в поле, добавление или удаление
 * блока) переписывает описание. Внизу — откат правок и помощь, слева от них
 * шестерёнка с пресетами оформления, в правом углу — масштаб (ползунок или
 * Ctrl+колесо).
 */
public class Main extends JFrame {

    /** Описание, с которого начинается работа. */
    private static final String DEFAULT_TEXT =
            "корень третьей степени из x-b в квадрате, это разделить на x-2";

    /** Кегль описания при масштабе 100%. */
    private static final int INPUT_SIZE = 16;

    private final JTextArea input = new JTextArea();
    private final JLabel status = new JLabel(" ");
    private final JComboBox<String> mode = new JComboBox<>(
            new String[]{"Синтаксис", "Русский текст", "Нейросеть (эксперимент)"});
    private final PreviewPanel preview = new PreviewPanel();
    private final BlockPanel blocks = new BlockPanel();
    private final Ribbon ribbon = new Ribbon();
    private final JButton undoBtn = new JButton("\u27F2 Отменить");
    private final JButton redoBtn = new JButton("\u27F3 Вернуть");
    /** Кнопки для Word и шестерёнка — их рисунки перерисовываются при смене пресета. */
    private final JPanel wordBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final JButton gear = new JButton();
    private final JSlider zoomSlider = new JSlider(50, 200, 100);
    private final JLabel zoomLabel = new JLabel("100%", JLabel.CENTER);
    /** Ползунок масштаба выставлен программно — его событие не считается выбором пользователя. */
    private boolean zoomSyncing;

    /** Последняя разобранная формула — из текста или из блоков. */
    private Ast.Row formula;
    /** Режим, в котором получена формула: пользователь мог уже переключить поле режима. */
    private int parsedMode;
    /** История правок — снимки текста с режимом; historyPos — текущее состояние. */
    private record Snapshot(String text, int mode) {}
    private final List<Snapshot> history = new ArrayList<>();
    private int historyPos;

    /** Текст переписан программно (правка блоков, откат) — заново его не читать. */
    private boolean syncing;
    /** Текст изменён, но ещё не перечитан (срабатывает таймер 400 мс). */
    private boolean edited;

    /** Таймер отложенного обновления (чтобы не пересобирать на каждом символе). */
    private final javax.swing.Timer refreshTimer = new javax.swing.Timer(400, e -> {
        readText();
        commit();
    });

    private final RuEngine ruEngine = new RuEngine();
    private static final File MODEL_FILE = new File("models", "nn-tagger.zip");

    public Main() {
        this(true);
    }

    /** neural = false — окно без нейросети (для автоматических проверок): модель не загружается и не обучается. */
    Main(boolean neural) {
        super("Генератор формул для Word");
        Theme.apply(Theme.current(), false); // пресет, выбранный в прошлый раз
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        ((JPanel) getContentPane()).setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setLayout(new BorderLayout(8, 8));

        add(buildCenter(), BorderLayout.CENTER);
        add(buildBottom(), BorderLayout.SOUTH);
        // поля окна созданы раньше, чем применена тема, — при первом запуске программы
        // они получили бы стандартный вид Java вместо FlatLaf
        SwingUtilities.updateComponentTreeUI(this);
        Theme.onChange(this::themeChanged);
        themeChanged();

        mode.setSelectedIndex(1); // русский текст
        input.setText(DEFAULT_TEXT);
        initInput();
        readText();
        commit();
        updateHistoryButtons();
        setZoom(Theme.zoom(), false);

        if (neural) {
            initNeural(); // загрузить готовую модель или обучить в фоне
        }

        setSize(1400, 840);
        setLocationRelativeTo(null);
    }

    // --- сборка интерфейса ---

    /** Слева — кнопки для Word над готовой формулой и описанием, справа — лента блоков над формулой из блоков. */
    private JComponent buildCenter() {
        JSplitPane left = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                titled("Готовая формула", preview), buildInputPanel());
        left.setDividerLocation(230);
        left.setResizeWeight(0.3);
        left.setBorder(null);
        JPanel leftColumn = new JPanel(new BorderLayout(0, 0));
        leftColumn.add(wordBar, BorderLayout.NORTH);
        leftColumn.add(left, BorderLayout.CENTER);

        JPanel rightColumn = new JPanel(new BorderLayout(0, 0));
        rightColumn.add(titled("Добавить блок", ribbon), BorderLayout.NORTH);
        rightColumn.add(titled("Формула из блоков", blocks), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftColumn, rightColumn);
        split.setDividerLocation(480);
        split.setResizeWeight(0.35);
        split.setBorder(null);
        return split;
    }

    private static JComponent titled(String title, JComponent component) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder(title));
        panel.add(component, BorderLayout.CENTER);
        return panel;
    }

    /**
     * Кнопки для Word — как группа ленты: рисунок и подпись у каждой.
     * Перестраивается при смене пресета (рисунки зависят от цветов темы).
     */
    private void buildWordBar() {
        wordBar.removeAll();
        wordBar.setOpaque(false);
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.setRollover(true);
        bar.setLayout(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bar.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        row.setOpaque(false);
        row.add(new TileButton(Icons.paste(), "Вставить в Word",
                () -> runSafely(() -> {
                    Ast.Row current = currentFormula();
                    String linear = MathMlGen.toLinear(current);
                    WordBridge.copyEquationForWord(MathMlGen.toMathMl(current), linear);
                    ok("Готово — в Word нажмите Ctrl+V. Линейная запись: " + linear);
                })));
        row.add(new TileButton(Icons.openWord(), "Открыть в Word",
                () -> runSafely(() -> {
                    WordBridge.openInWord(MathMlGen.toMathMl(currentFormula()));
                    ok("Формула открыта в Word.");
                })));
        row.add(new TileButton(Icons.copyText(), "Копировать как текст",
                () -> runSafely(() -> {
                    String linear = MathMlGen.toLinear(currentFormula());
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(linear), null);
                    ok("Скопировано: " + linear);
                })));
        bar.add(Ribbon.group(row, "Word"));
        wordBar.add(bar);
        wordBar.revalidate();
        wordBar.repaint();
    }

    private JComponent buildInputPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        JPanel head = new JPanel(new BorderLayout(8, 0));
        JLabel caption = new JLabel("Описание формулы:");
        caption.setForeground(Theme.label());
        head.add(caption, BorderLayout.WEST);
        head.add(mode, BorderLayout.EAST);
        panel.add(head, BorderLayout.NORTH);

        input.setRows(10);
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        JScrollPane scroll = new JScrollPane(input);
        panel.add(scroll, BorderLayout.CENTER);
        // Ctrl+колесо над описанием, формулой и блоками — масштаб, а не прокрутка
        zoomOnWheel(scroll, blocks);
        preview.addMouseWheelListener(e -> {
            if (e.isControlDown()) {
                e.consume();
                zoomStep(e.getWheelRotation());
            }
        });
        return panel;
    }

    /** Снизу — шестерёнка и кнопки слева, масштаб справа; под ними — строка состояния. */
    private JComponent buildBottom() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        JPanel row = new JPanel(new BorderLayout(12, 0));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton clearBtn = new JButton("Очистить");
        JButton helpBtn = new JButton("Справка…");
        JButton trainBtn = new JButton("Обучить сеть");
        gear.setToolTipText("Оформление окна — пресеты темы и цвета");
        gear.putClientProperty("JButton.squareSize", Boolean.TRUE);
        gear.addActionListener(e -> showPresets());
        for (JButton button : new JButton[]{gear, undoBtn, redoBtn, clearBtn, helpBtn, trainBtn}) {
            buttons.add(button);
        }
        row.add(buttons, BorderLayout.WEST);
        row.add(zoomControl(), BorderLayout.EAST);
        bottom.add(row, BorderLayout.CENTER);

        status.setForeground(Theme.muted());
        bottom.add(status, BorderLayout.SOUTH);

        undoBtn.addActionListener(e -> undo());
        redoBtn.addActionListener(e -> redo());
        clearBtn.addActionListener(e -> input.setText(""));
        helpBtn.addActionListener(e -> showHelp());
        trainBtn.addActionListener(e -> retrainNeural());
        return bottom;
    }

    /** Ползунок масштаба в правом нижнем углу: −  …  + и проценты. */
    private JComponent zoomControl() {
        JPanel zoom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        JButton out = new JButton("−");
        JButton in = new JButton("+");
        for (JButton button : new JButton[]{out, in}) {
            button.setToolTipText(button == out ? "Отдалить" : "Приблизить");
            button.setFocusable(false); // курсор остаётся в поле формулы
            button.putClientProperty("JButton.buttonType", "square");
            button.setMargin(new java.awt.Insets(1, 6, 1, 6));
        }
        out.addActionListener(e -> setZoom(Theme.zoom() - 0.1, true));
        in.addActionListener(e -> setZoom(Theme.zoom() + 0.1, true));

        zoomSlider.setMajorTickSpacing(50);
        zoomSlider.setMinorTickSpacing(10);
        zoomSlider.setSnapToTicks(true);
        zoomSlider.setPreferredSize(new Dimension(140, zoomSlider.getPreferredSize().height));
        zoomSlider.setToolTipText("Масштаб формулы, блоков и описания");
        zoomSlider.addChangeListener(e -> {
            if (!zoomSyncing) setZoom(zoomSlider.getValue() / 100d, true); // двигает пользователь
        });

        zoomLabel.setPreferredSize(new Dimension(48, zoomLabel.getPreferredSize().height));
        zoomLabel.setToolTipText("Щелчок — вернуть 100%");
        zoomLabel.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        zoomLabel.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseReleased(java.awt.event.MouseEvent e) {
                setZoom(1, true);
            }
        });
        zoom.add(out);
        zoom.add(zoomSlider);
        zoom.add(in);
        zoom.add(zoomLabel);
        return zoom;
    }

    /** Ctrl+колесо над формулой, описанием или блоками — масштаб: на шаг колеса 10%. */
    /**
     * Ctrl+колесо над содержимым прокручиваемых панелей — масштаб: на шаг колеса 10%.
     *
     * Слушатель стоит на панели просмотра, а не на полях внутри: событие колеса
     * уходит первому предку со слушателем, и тогда собственная прокрутка панели
     * не получила бы его вовсе. Поэтому без Ctrl событие передаётся самой панели.
     */
    private void zoomOnWheel(JScrollPane... panes) {
        for (JScrollPane pane : panes) {
            JViewport viewport = pane.getViewport();
            viewport.addMouseWheelListener(e -> {
                if (e.isControlDown()) {
                    e.consume();
                    zoomStep(e.getWheelRotation());
                    return;
                }
                pane.dispatchEvent(new MouseWheelEvent(pane, e.getID(), e.getWhen(), e.getModifiers(),
                        e.getX() + viewport.getX(), e.getY() + viewport.getY(),
                        e.getXOnScreen(), e.getYOnScreen(), e.getClickCount(), e.isPopupTrigger(),
                        e.getScrollType(), e.getScrollAmount(), e.getWheelRotation(), e.getPreciseWheelRotation()));
            });
        }
    }

    /** Шаг масштаба колесом: вверх — приблизить на 10%, вниз — отдалить. */
    private void zoomStep(int rotation) {
        setZoom((Math.round(Theme.zoom() * 10) - rotation) / 10d, true);
    }

    /** Масштаб формулы, блоков и описания (1 — 100%); save — запомнить выбор. */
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
        input.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, INPUT_SIZE)
                .deriveFont((float) (INPUT_SIZE * zoom)));
        revalidate();
    }

    /** Палитра пресетов у шестерёнки: светлые и тёмные темы с акцентным цветом; текущий отмечен галочкой. */
    private void showPresets() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        panel.setOpaque(false);
        for (Theme.Preset preset : Theme.PRESETS) {
            boolean current = preset.equals(Theme.current());
            TileButton chip = new TileButton(Icons.swatch(preset, 24),
                    (current ? "✓ " : "") + preset.name(), () -> Theme.apply(preset, true));
            chip.setToolTipText(current ? "Текущее оформление" : "Применить оформление «" + preset.name() + "»");
            panel.add(chip);
        }
        JPopupMenu menu = new JPopupMenu();
        menu.setBorder(BorderFactory.createEmptyBorder(4, 6, 6, 6));
        menu.add(panel);
        int height = menu.getPreferredSize().height;
        menu.show(gear, 0, -height - 2);
    }

    /** Пресет сменился: рисунки кнопок и цвета панелей берутся из новой темы. */
    private void themeChanged() {
        buildWordBar();
        gear.setIcon(Icons.gear(16));
        ribbon.rebuild();
        blocks.refreshTheme();
        preview.refreshTheme();
    }

    private void initInput() {
        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { typed(); }
            @Override public void removeUpdate(DocumentEvent e) { typed(); }
            @Override public void changedUpdate(DocumentEvent e) { typed(); }

            private void typed() {
                if (syncing) return; // программная запись не считается правкой пользователя
                edited = true;
                refreshTimer.restart();
            }
        });
        // смена режима переводит описание на язык нового режима — формула и блоки не меняются
        mode.addActionListener(e -> switchMode());
        // правка блока или выбор на ленте переписывает описание
        blocks.onChange(this::readBlocks);
        ribbon.onInsert(blocks::insert);
        bind("control Z", "undo", this::undo);
        bind("control Y", "redo", this::redo);
    }

    /** Ctrl+Z и Ctrl+Y действуют во всём окне: и в описании, и в полях блоков. */
    private void bind(String key, String name, Runnable action) {
        JRootPane root = getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), name);
        root.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    // --- текст -> формула и блоки ---

    /** Текст описания изменился: разбираем заново, обновляем формулу и блоки. */
    private void readText() {
        if (syncing) return;
        edited = false;
        parsedMode = mode.getSelectedIndex();
        try {
            Ast.Row parsed = parseText();
            show(parsed);
            blocks.showFormula(parsed);
            List<String> skipped = skippedWords();
            if (russianInSyntaxMode()) {
                warn("Похоже на русский текст: переключите режим на «Русский текст».");
            } else if (skipped.isEmpty()) {
                okSilent("Разобрано.");
            } else {
                warn("Незнакомые слова пропущены: " + quoted(skipped)
                        + " — формула собрана без них. Перефразируйте или включите режим «Нейросеть».");
            }
        } catch (Exception ex) {
            formula = null;
            if (input.getText().isBlank()) {
                preview.clear();
                okSilent("Формула пуста: напишите описание слева или добавьте блок с ленты справа.");
            } else {
                preview.markStale();
                status.setForeground(new Color(170, 0, 0));
                status.setText("Не разобрано: " + ex.getMessage()
                        + (russianInSyntaxMode() ? " — похоже на русский текст: переключите режим на «Русский текст»." : ""));
            }
        }
    }

    /** Незнакомые слова последнего разбора (есть только у русского текста). */
    private List<String> skippedWords() {
        return mode.getSelectedIndex() == 0 ? List.of() : ruEngine.skippedWords();
    }

    /** Русские слова в режиме «Синтаксис»: парсер разберёт их в бессмысленное произведение букв. */
    private boolean russianInSyntaxMode() {
        return mode.getSelectedIndex() == 0
                && input.getText().chars().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.CYRILLIC);
    }

    /** Пользователь переключил режим: описание переводится на язык нового режима, формула та же. */
    private void switchMode() {
        if (syncing) return;
        int target = mode.getSelectedIndex();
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
        okSilent("Разобрано.");
    }

    /** Переключает режим программно — без перевода описания. */
    private void selectMode(int index) {
        syncing = true;
        try {
            mode.setSelectedIndex(index);
        } finally {
            syncing = false;
        }
    }

    /** Блоки изменились: собираем формулу из них и переписываем текст описания. */
    private void readBlocks() {
        if (syncing) return;
        try {
            Ast.Row built = blocks.formula();
            show(built);
            String text = describe(built);
            if (!text.equals(input.getText())) write(text);
            commit();
            updateHistoryButtons();
            parsedMode = mode.getSelectedIndex();
            okSilent("Разобрано.");
        } catch (Exception ex) {
            formula = null;
            preview.markStale();
            status.setForeground(new Color(170, 0, 0));
            status.setText("Не разобрано: " + ex.getMessage());
        }
    }

    private Ast.Row parseText() {
        String text = input.getText().trim();
        return switch (mode.getSelectedIndex()) {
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

    /** Формула → текст описания на языке текущего режима. */
    private String describe(Ast.Row built) {
        return mode.getSelectedIndex() == 0 ? SynGen.toSyntax(built) : RuGen.toRussian(built);
    }

    private void show(Ast.Row built) {
        formula = built;
        preview.showFormula(built, MathMlGen.toLinear(built));
    }

    /** Переписывает текст описания программно: таймер разбора не запускается. */
    private void write(String text) {
        refreshTimer.stop();
        syncing = true;
        try {
            input.setText(text);
        } finally {
            syncing = false;
        }
    }

    /** Последняя разобранная формула — то, что уйдёт в Word. */
    private Ast.Row currentFormula() {
        if (formula == null) {
            throw new FormulaException("формула не разобрана — исправьте описание или блоки");
        }
        if (Ast.isBlank(formula)) {
            throw new FormulaException("формула пуста — добавьте блок с ленты или напишите описание");
        }
        return formula;
    }

    // --- откат и возврат: история — снимки текста описания ---

    /** Запоминает текущий текст как последнее состояние истории. */
    private void commit() {
        Snapshot snap = new Snapshot(input.getText(), mode.getSelectedIndex());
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

    /** Восстанавливает текст и режим из истории и заново собирает по ним формулу и блоки. */
    private void restore() {
        Snapshot snap = history.get(historyPos);
        selectMode(snap.mode());
        write(snap.text());
        readText();
        updateHistoryButtons();
    }

    private void updateHistoryButtons() {
        undoBtn.setEnabled(historyPos > 0);
        redoBtn.setEnabled(historyPos < history.size() - 1);
    }

    // --- нейросеть ---

    private void initNeural() {
        if (MODEL_FILE.isFile()) {
            try {
                ruEngine.loadNn(MODEL_FILE);
                ok("Нейросеть загружена: " + MODEL_FILE.getPath());
                return;
            } catch (Exception e) {
                status.setText("Модель не загрузилась, будет обучена заново");
            }
        }
        retrainNeural();
    }

    /** Обучение в фоновом потоке, чтобы не подвешивать интерфейс. */
    private void retrainNeural() {
        File dir = MODEL_FILE.getParentFile();
        if (dir != null) {
            dir.mkdirs();
        }
        status.setForeground(Theme.muted());
        status.setText("Обучение нейросети (2 000 описаний, фон)…");
        new SwingWorker<Double, Void>() {
            @Override
            protected Double doInBackground() throws Exception {
                DatasetGen gen = new DatasetGen(System.currentTimeMillis());
                return ruEngine.trainNn(gen.generate(2000), 15, MODEL_FILE);
            }

            @Override
            protected void done() {
                try {
                    ok("Нейросеть обучена (ошибка " + String.format("%.4f", get())
                            + "), модель: " + MODEL_FILE.getPath());
                } catch (Exception e) {
                    fail(e);
                }
            }
        }.execute();
    }

    // --- служебное ---

    private interface Action {
        void run() throws Exception;
    }

    private void runSafely(Action action) {
        try {
            action.run();
        } catch (Exception ex) {
            fail(ex);
        }
    }

    private void ok(String message) {
        status.setForeground(new Color(0, 110, 0));
        status.setText(message);
    }

    private void okSilent(String message) {
        status.setForeground(Theme.muted());
        status.setText(message);
    }

    /** Формула собрана, но не из всех слов описания — предупреждение вместо «Разобрано». */
    private void warn(String message) {
        status.setForeground(new Color(150, 80, 0));
        status.setText(message);
    }

    private static String quoted(List<String> words) {
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append('«').append(w).append('»');
        }
        return sb.toString();
    }

    private void fail(Exception ex) {
        status.setForeground(new Color(170, 0, 0));
        status.setText("Ошибка: " + ex.getMessage());
    }

    private void showHelp() {
        String help = """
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
                      Греческие, функции, символы — по именам (alpha, sin, infty, pm, le …)
                   Русский текст — описание словами. Незнакомое слово пропускается,
                   и строка статуса предупреждает об этом; режим «Нейросеть»
                   угадывает роль таких слов сам:
                      «интеграл от нуля до единицы от икс в квадрате»
                      «дробь числитель икс плюс один знаменатель икс минус один»
                      «корень третьей степени из икс», «икс в квадрате»
                      «предел синус от икс делить на икс при икс стремится к нулю»
                      «матрица (а, бэ; це, дэ)», «определитель (а, бэ; це, дэ)»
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

                3. БЛОКИ СПРАВА — та же формула в виде блоков с местами для
                   букв и цифр.
                   • буквы и цифры вписываются прямо в поля блоков; у функции
                     отдельные поля — имя, основание и аргумент; клетки матрицы
                     — такие же поля, в них можно и перетащить блок;
                   • готовый блок перетаскивается мышью за шапку — внутри
                     формулы или в другое поле (из числителя в знаменатель,
                     под корень, в показатель); интеграл, сумма и предел всегда
                     встают в конец поля: всё, что после них, — их выражение;
                   • «×» в шапке удаляет блок.
                   Любая правка блока сразу меняет готовую формулу и описание.

                4. ГОТОВАЯ ФОРМУЛА СЛЕВА СВЕРХУ — то, что уйдёт в Word.
                   Пока описание не разбирается, формула остаётся бледной.

                КНОПКИ
                   Вставить в Word — формула в буфер обмена; в Word нажмите Ctrl+V
                   Открыть в Word — новый документ с формулой
                   Копировать как текст — линейная запись формулы
                   ⟲ Отменить / ⟳ Вернуть (Ctrl+Z / Ctrl+Y) — откат и возврат
                   правок текста и блоков
                   Очистить — убрать формулу
                   Справка… — это окно
                   Обучить сеть — переобучение нейросети на новых примерах
                   Шестерёнка — оформление окна: светлые и тёмные пресеты
                   с акцентным цветом; выбор запоминается

                МАСШТАБ
                   Ctrl+колесо над формулой, описанием или блоками —
                   приблизить и отдалить; то же — ползунок в правом нижнем
                   углу окна (щелчок по процентам возвращает 100%).
                """;
        JTextArea area = new JTextArea(help);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JDialog dialog = new JDialog(this, "Справка", false);
        dialog.add(new JScrollPane(area));
        dialog.setSize(720, 680);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            new Main().setVisible(true);
        });
    }
}
