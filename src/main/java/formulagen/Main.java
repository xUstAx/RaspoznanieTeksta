package formulagen;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;

/**
 * Главное окно: поле текстового описания формулы и кнопки вставки в Word.
 */
public class Main extends JFrame {

    private final JTextArea input = new JTextArea();
    private final JLabel status = new JLabel(" ");

    public Main() {
        super("Генератор формул для Word");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        ((JPanel) getContentPane()).setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        // --- верх: подпись и поле ввода ---
        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(new JLabel("Опишите формулу:"), BorderLayout.NORTH);

        input.setRows(4);
        input.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 15));
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        // пример для быстрого старта
        input.setText("int_0^{infty} e^{-x^2} dx = sqrt{pi}/2");
        top.add(new JScrollPane(input), BorderLayout.CENTER);
        add(top, BorderLayout.CENTER);

        // --- низ: кнопки и статус ---
        JPanel bottom = new JPanel();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));

        JPanel buttons = new JPanel();
        JButton toClipboard = new JButton("Вставить в Word (Ctrl+V)");
        JButton openWord = new JButton("Открыть в Word");
        JButton copyText = new JButton("Копировать как текст");
        JButton syntax = new JButton("Синтаксис…");
        buttons.add(toClipboard);
        buttons.add(openWord);
        buttons.add(copyText);
        buttons.add(syntax);
        bottom.add(buttons);

        status.setForeground(new Color(120, 120, 120));
        status.setAlignmentX(LEFT_ALIGNMENT);
        bottom.add(Box.createVerticalStrut(4));
        bottom.add(status);

        add(bottom, BorderLayout.SOUTH);

        // --- действия ---
        toClipboard.addActionListener(e -> runSafely(() -> {
            String linear = FormulaGenerator.copyToClipboardForWord(input.getText().trim());
            ok("Готово — в Word нажмите Ctrl+V. Линейная запись: " + linear);
        }));
        openWord.addActionListener(e -> runSafely(() -> {
            FormulaGenerator.openInWord(input.getText().trim());
            ok("Формула открыта в Word.");
        }));
        copyText.addActionListener(e -> {
            try {
                String linear = FormulaGenerator.generateLinear(input.getText().trim());
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(linear), null);
                ok("Скопировано: " + linear);
            } catch (Exception ex) {
                fail(ex);
            }
        });
        syntax.addActionListener(e -> showSyntax());

        setSize(640, 320);
        setLocationRelativeTo(null);
    }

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

    private void fail(Exception ex) {
        status.setForeground(new Color(170, 0, 0));
        status.setText("Ошибка: " + ex.getMessage());
    }

    /** Окно с краткой справкой по синтаксису описания. */
    private void showSyntax() {
        String help = """
                КАК ОПИСЫВАТЬ ФОРМУЛУ

                Дробь            a/b  или  frac{a}{b}
                Степень          x^2,  x^{n+1}
                Нижний индекс    x_1,  x_{i+1}
                Оба индекса      x_1^2
                Корень           sqrt{x},  корень степени n: root{n}{x}
                Модуль           abs{x+y}
                Большой оператор int, iint, oint, sum, prod, lim:
                                 int_0^1 f(x) dx
                                 sum_{i=1}^{n} i^2
                                 lim_{x to 0} sin(x)/x
                Скобки           ( ) [ ] и { } внутри описаний аргументов

                Греческие буквы по именам:
                  alpha beta gamma delta theta pi lambda sigma phi omega
                  заглавные: Alpha Gamma Delta Theta Lambda Pi Sigma Phi Omega

                Функции (прямым шрифтом):
                  sin cos tan cot sec csc arcsin arccos arctan
                  sinh cosh tanh ln log lg exp max min det

                Символы:
                  infty (∞)  to (→)  times (×)  cdot (·)  pm (±)
                  ne (≠)  le (≤)  ge (≥)  approx (≈)  partial (∂)  nabla (∇)
                  in (∈)  notin (∉)  subset (⊂)  cup (∪)  cap (∩)  emptyset (∅)

                Примеры:
                  sqrt{b^2 - 4ac}              — корень из дискриминанта
                  frac{-b pm sqrt{b^2-4ac}}{2a} — формула корней квадратного уравнения
                  sum_{k=0}^{infty} x^k/k!
                """;
        JTextArea area = new JTextArea(help);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JDialog dialog = new JDialog(this, "Синтаксис описания формулы", false);
        dialog.add(new JScrollPane(area));
        dialog.setSize(560, 560);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Main().setVisible(true));
    }
}
