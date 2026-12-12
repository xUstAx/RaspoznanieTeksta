package formulagen;

import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Панель предпросмотра слева: нарисованная формула (JLatexMath), под ней
 * подпись — её линейная запись. Пока описание не разбирается, прежняя
 * формула остаётся, но бледнеет.
 */
public class PreviewPanel extends JComponent {

    /** Кегль формулы; длинная формула уменьшается, чтобы влезть в панель. */
    private static final float FORMULA_SIZE = 34f;
    /** Поля панели и отступ подписи от формулы. */
    private static final int PAD = 12;
    private static final Font CAPTION_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    private static final FontMetrics CAPTION_METRICS = metrics(CAPTION_FONT);
    private static final Color STALE_COLOR = new Color(190, 190, 190);
    private static final Color CAPTION_COLOR = new Color(110, 110, 110);

    private TeXIcon icon;
    private boolean stale;
    private String notice;

    /** Подпись под формулой: линейная запись. */
    private String caption = "";

    public PreviewPanel() {
        setBackground(Color.WHITE);
        setOpaque(true);
    }

    /** Показывает формулу, собранную из описания; linear — подпись под ней. */
    public void showFormula(Ast.Row formula, String linear) {
        String latex = LatexGen.toLatex(formula);
        icon = null;
        notice = null;
        if (!latex.isBlank()) {
            try {
                icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_DISPLAY, FORMULA_SIZE);
            } catch (RuntimeException e) {
                notice = "Эту формулу не удалось нарисовать"; // подпись остаётся
            }
        }
        stale = false;
        caption = linear;
        repaint();
    }

    /** Описание перестало разбираться: формула остаётся, но бледнеет. */
    public void markStale() {
        stale = true;
        repaint();
    }

    /** Убирает формулу и подпись. */
    public void clear() {
        icon = null;
        notice = null;
        stale = false;
        caption = "";
        repaint();
    }

    /** Линейная запись из подписи. */
    public String getCaptionText() {
        return caption;
    }

    /** Высота полосы подписи при данной ширине панели. */
    int captionHeight(int panelWidth) {
        if (caption.isBlank()) return 0;
        return wrap(caption, CAPTION_METRICS, panelWidth - 2 * PAD).size()
                * CAPTION_METRICS.getHeight() + PAD;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0;
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, getWidth(), getHeight());

        int capHeight = captionHeight(getWidth());
        Graphics2D area = (Graphics2D) g.create();
        paintFormula(area, getHeight() - capHeight);
        area.dispose();

        if (capHeight > 0) {
            int line = CAPTION_METRICS.getHeight();
            g.setFont(CAPTION_FONT);
            g.setColor(CAPTION_COLOR);
            int y = getHeight() - capHeight + PAD / 2 + g.getFontMetrics().getAscent();
            for (String s : wrap(caption, CAPTION_METRICS, getWidth() - 2 * PAD)) {
                g.drawString(s, PAD, y);
                y += line;
            }
        }
    }

    /** Рисует формулу по центру области высотой areaHeight (без полосы подписи). */
    private void paintFormula(Graphics2D g, int areaHeight) {
        if (icon == null) {
            if (notice != null) {
                g.setFont(CAPTION_FONT);
                g.setColor(CAPTION_COLOR);
                g.drawString(notice, PAD, PAD + g.getFontMetrics().getAscent());
            }
            return;
        }
        // длинная формула уменьшается, чтобы влезть в панель
        double fit = Math.min((double) (getWidth() - 2 * PAD) / icon.getIconWidth(),
                (double) (areaHeight - 2 * PAD) / icon.getIconHeight());
        double scale = Math.max(0.05, Math.min(1d, fit));
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(scale, scale);
        // paintIcon принимает левый верхний угол рамки формулы
        int x = Math.max(PAD, (int) ((getWidth() / scale - icon.getIconWidth()) / 2));
        int y = Math.max(PAD, (int) ((areaHeight / scale - icon.getIconHeight()) / 2));
        icon.setForeground(stale ? STALE_COLOR : Color.BLACK);
        icon.paintIcon(this, g, x, y);
    }

    /** Переносит текст по словам под заданную ширину (длинное слово рвётся посимвольно). */
    static List<String> wrap(String text, FontMetrics fm, int width) {
        if (width <= 0) return List.of(text);
        List<String> lines = new ArrayList<>();
        int start = 0;
        int n = text.length();
        while (start < n) {
            int end = start;
            while (end < n && fm.stringWidth(text.substring(start, end + 1)) <= width) end++;
            if (end == n) {
                lines.add(text.substring(start));
                break;
            }
            // отступаем до последнего пробела, чтобы не рвать слово
            int space = text.lastIndexOf(' ', end);
            int cut = space > start ? space : end;
            lines.add(text.substring(start, cut));
            start = cut;
            while (start < n && text.charAt(start) == ' ') start++;
        }
        return lines;
    }

    private static FontMetrics metrics(Font font) {
        BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            return g.getFontMetrics(font);
        } finally {
            g.dispose();
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(340, 220);
    }
}
