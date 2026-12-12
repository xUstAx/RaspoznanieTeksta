package formulagen;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.Document;
import javax.swing.undo.CannotRedoException;
import javax.swing.undo.CannotUndoException;
import javax.swing.undo.UndoManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;

/**
 * Главное окно генератора формул.
 *
 * Сверху — выпадающие списки конструкций и символов (шаблоны вставляются
 * в описание), слева — динамический просмотр формулы, справа — поле
 * описания; кнопки отката/возврата редактирования и три режима разбора:
 * синтаксис, русский текст, нейросеть.
 */
public class Main extends JFrame {

    private final JTextArea input = new JTextArea();
    private final JLabel status = new JLabel(" ");
    private final JComboBox<String> mode = new JComboBox<>(
            new String[]{"Синтаксис", "Русский текст", "Нейросеть (эксперимент)"});
    private final PreviewPanel preview = new PreviewPanel();
    private final UndoManager undo = new UndoManager();

    private final RuEngine ruEngine = new RuEngine();
    private static final File MODEL_FILE = new File("models", "nn-tagger.zip");

    /** Таймер отложенного обновления просмотрщика (чтобы не пересобирать на каждом символе). */
    private final javax.swing.Timer refreshTimer = new javax.swing.Timer(400, e -> refreshPreview());

    public Main() {
        super("Генератор формул для Word");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        ((JPanel) getContentPane()).setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setLayout(new BorderLayout(8, 8));

        add(buildTopPanel(), BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildBottom(), BorderLayout.SOUTH);

        initUndo();
        refreshTimer.setRepeats(false);
        refreshPreview();

        // нейросеть: загрузить готовую модель или обучить в фоне
        initNeural();

        setSize(980, 560);
        setLocationRelativeTo(null);
    }

    // --- сборка интерфейса ---

    private JPanel buildTopPanel() {
        JPanel top = new JPanel(new BorderLayout(8, 4));

        JComboBox<String> constructs = new JComboBox<>(new String[]{
                "Дробь: frac{A}{B}",
                "Корень: sqrt{A}",
                "Корень n-й степени: root{N}{A}",
                "Интеграл: int_{A}^{B} …",
                "Сумма: sum_{i=1}^{n} …",
                "Произведение: prod_{i=1}^{n} …",
                "Предел: lim_{x to 0} …",
                "Степень: …^{2}",
                "Модуль: abs{A}"
        });
        JComboBox<String> symbols = new JComboBox<>(new String[]{
                "Греческие: alpha (α)", "beta (β)", "gamma (γ)", "delta (δ)", "pi (π)",
                "lambda (λ)", "sigma (σ)", "phi (φ)", "omega (ω)",
                "Функции: sin", "cos", "tan", "ln", "log", "exp",
                "Символы: infty (∞)", "to (→)", "pm (±)", "ne (≠)", "le (≤)", "ge (≥)",
                "times (×)", "cdot (·)", "approx (≈)", "partial (∂)"
        });

        JButton insert = new JButton("Вставить в описание");
        insert.addActionListener(e -> {
            Object src = constructs.getSelectedItem();
            String tmpl = switch (String.valueOf(src)) {
                case "Дробь: frac{A}{B}" -> "frac{}{}";
                case "Корень: sqrt{A}" -> "sqrt{}";
                case "Корень n-й степени: root{N}{A}" -> "root{}{}";
                case "Интеграл: int_{A}^{B} …" -> "int_{}^{} ";
                case "Сумма: sum_{i=1}^{n} …" -> "sum_{i=1}^{n} ";
                case "Произведение: prod_{i=1}^{n} …" -> "prod_{i=1}^{n} ";
                case "Предел: lim_{x to 0} …" -> "lim_{x to 0} ";
                case "Степень: …^{2}" -> "^{2}";
                case "Модуль: abs{A}" -> "abs{}";
                default -> "";
            };
            String sym = String.valueOf(symbols.getSelectedItem());
            String symText = sym.contains("(") ? sym.substring(sym.indexOf('(') + 1, sym.indexOf(')'))
                    : sym.substring(sym.indexOf(": ") + 2);
            String what = symText;
            insertAtCaret(tmpl.isEmpty() ? what : tmpl);
        });

        JPanel left = new JPanel(new GridLayout(1, 2, 4, 0));
        left.add(new JLabel("Конструкция:"));
        left.add(constructs);
        JPanel right = new JPanel(new GridLayout(1, 2, 4, 0));
        right.add(new JLabel("Символ/функция:"));
        right.add(symbols);

        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.add(left, BorderLayout.WEST);
        row.add(insert, BorderLayout.EAST);
        top.add(row, BorderLayout.CENTER);
        top.setBorder(BorderFactory.createTitledBorder("Собрать формулу из блоков"));
        return top;
    }

    private javax.swing.JComponent buildCenter() {
        javax.swing.JSplitPane split = new javax.swing.JSplitPane(
                javax.swing.JSplitPane.HORIZONTAL_SPLIT, preview, buildInputPanel());
        split.setDividerLocation(360);
        split.setResizeWeight(0.3);
        return split;
    }

    private JPanel buildInputPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.add(new JLabel("Описание формулы:"), BorderLayout.WEST);
        head.add(mode, BorderLayout.EAST);
        p.add(head, BorderLayout.NORTH);

        input.setRows(10);
        input.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 15));
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        input.setText("frac{-b pm sqrt{b^2 - 4ac}}{2a}");
        p.add(new JScrollPane(input), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildBottom() {
        JPanel bottom = new JPanel();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));

        JPanel row1 = new JPanel();
        JButton toWord = new JButton("Вставить в Word (Ctrl+V)");
        JButton openWord = new JButton("Открыть в Word");
        JButton copyText = new JButton("Копировать как текст");
        row1.add(toWord);
        row1.add(openWord);
        row1.add(copyText);

        JPanel row2 = new JPanel();
        JButton undoBtn = new JButton("⟲ Отменить");
        JButton redoBtn = new JButton("⟳ Вернуть");
        JButton clearBtn = new JButton("Очистить");
        JButton syntaxBtn = new JButton("Синтаксис…");
        JButton trainBtn = new JButton("Обучить сеть");
        row2.add(undoBtn);
        row2.add(redoBtn);
        row2.add(clearBtn);
        row2.add(syntaxBtn);
        row2.add(trainBtn);

        bottom.add(row1);
        bottom.add(Box.createVerticalStrut(4));
        bottom.add(row2);
        bottom.add(Box.createVerticalStrut(4));

        status.setForeground(new Color(120, 120, 120));
        status.setAlignmentX(LEFT_ALIGNMENT);
        bottom.add(status);

        toWord.addActionListener(e -> runSafely(() -> {
            String mathMl = currentMathMl();
            String linear = linearOfCurrent();
            WordBridge.copyEquationForWord(mathMl, linear);
            ok("Готово — в Word нажмите Ctrl+V. Линейная запись: " + linear);
        }));
        openWord.addActionListener(e -> runSafely(() -> {
            WordBridge.openInWord(currentMathMl());
            ok("Формула открыта в Word.");
        }));
        copyText.addActionListener(e -> {
            try {
                String linear = linearOfCurrent();
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(linear), null);
                ok("Скопировано: " + linear);
            } catch (Exception ex) {
                fail(ex);
            }
        });

        undoBtn.addActionListener(e -> {
            try {
                if (undo.canUndo()) {
                    undo.undo();
                }
            } catch (CannotUndoException ignored) { }
        });
        redoBtn.addActionListener(e -> {
            try {
                if (undo.canRedo()) {
                    undo.redo();
                }
            } catch (CannotRedoException ignored) { }
        });
        clearBtn.addActionListener(e -> input.setText(""));
        syntaxBtn.addActionListener(e -> showSyntax());
        trainBtn.addActionListener(e -> retrainNeural());

        return bottom;
    }

    // --- undo/redo ---

    private void initUndo() {
        Document doc = input.getDocument();
        doc.addUndoableEditListener(e -> undo.addEdit(e.getEdit()));
        doc.addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refreshTimer.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { refreshTimer.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { refreshTimer.restart(); }
        });
        // смена режима меняет разбор того же текста — просмотр тоже обновляется
        mode.addActionListener(e -> refreshTimer.restart());
    }

    private void insertAtCaret(String text) {
        int pos = input.getCaretPosition();
        input.insert(text, pos);
        input.requestFocusInWindow();
    }

    // --- разбор по текущему режиму ---

    private Ast.Row currentFormula() {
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

    private String currentMathMl() {
        return MathMlGen.toMathMl(currentFormula());
    }

    private String linearOfCurrent() {
        return MathMlGen.toLinear(currentFormula());
    }

    private void refreshPreview() {
        try {
            Ast.Row formula = currentFormula();
            preview.showFormula(formula, MathMlGen.toLinear(formula));
            okSilent("Разобрано.");
        } catch (Exception ex) {
            if (input.getText().trim().isEmpty()) {
                preview.clear();
            } else {
                preview.markStale();
            }
            status.setForeground(new Color(170, 0, 0));
            status.setText("Не разобрано: " + ex.getMessage());
        }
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
        status.setForeground(new Color(120, 120, 120));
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
        status.setForeground(new Color(120, 120, 120));
        status.setText(message);
    }

    private void fail(Exception ex) {
        status.setForeground(new Color(170, 0, 0));
        status.setText("Ошибка: " + ex.getMessage());
    }

    private void showSyntax() {
        String help = """
                ТРИ РЕЖИМА ВВОДА

                1. СИНТАКСИС — компактная запись:
                   Дробь            a/b  или  frac{a}{b}
                   Степень/индекс   x^2,  x_{i+1},  x_1^2
                   Корень           sqrt{x},  root{3}{x}
                   Интеграл         int_0^1 x^2 dx
                   Сумма            sum_{i=1}^{n} i^2
                   Предел           lim_{x to 0} sin(x)/x
                   Греческие, функции, символы — по именам (alpha, sin, infty, pm, le …)

                2. РУССКИЙ ТЕКСТ — описание словами:
                   «интеграл от нуля до единицы от икс в квадрате»
                   «дробь числитель икс плюс один знаменатель икс минус один»
                   «корень степени три из икс»
                   «предел синус от икс делить на икс при икс стремится к нулю»
                   «отношение игрек к зет плюс пять»

                3. НЕЙРОСЕТЬ — тот же русский текст, но роли незнакомых слов
                   угадывает нейросеть (DL4J, LSTM), обученная на тысячах
                   синтетических описаний. Слова, которых нет в словаре,
                   распознаются по контексту.

                КНОПКИ
                   ⟲ Отменить / ⟳ Вернуть — откат и возврат правок описания
                   Вставить в Word (Ctrl+V) — формула в буфер обмена
                   Открыть в Word — новый документ с формулой
                   Обучить сеть — переобучение нейросети на новых примерах
                """;
        JTextArea area = new JTextArea(help);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JDialog dialog = new JDialog(this, "Помощь", false);
        dialog.add(new JScrollPane(area));
        dialog.setSize(620, 560);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                javax.swing.UIManager.setLookAndFeel(new com.formdev.flatlaf.FlatLightLaf());
            } catch (Exception ignored) { }
            new Main().setVisible(true);
        });
    }
}
