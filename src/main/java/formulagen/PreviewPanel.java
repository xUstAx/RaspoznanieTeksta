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
import java.util.ArrayList;
import java.util.List;

/**
 * Панель предпросмотра слева: нарисованная формула (JLatexMath), под ней
 * подпись — её линейная запись. Пока описание не разбирается, прежняя
 * формула остаётся, но бледнеет. Кегль растёт вместе с масштабом окна.
 */
public class PreviewPanel extends JComponent {

    /** Кегль формулы при масштабе 100%; длинная формула уменьшается, чтобы влезть в панель. */
    private static final float FORMULA_SIZE = 34f;
    private static final float CAPTION_SIZE = 12f;
    /** Поля панели и отступ подписи от формулы. */
    private static final int PAD = 12;

    private TeXIcon icon;
    private boolean stale;
    private String notice;
    /** LaTeX последней показанной формулы — по нему она перерисовывается при смене масштаба или темы. */
    private String latex = "";
    /** Масштаб: 1 — 100%. */
    private double scale = 1;

    /** Подпись под формулой: линейная запись. */
    private String caption = "";

    public PreviewPanel() {
        setBackground(Theme.paper());
        setOpaque(true);
    }

    /** Показывает формулу, собранную из описания; linear — подпись под ней. */
    public void showFormula(Ast.Row formula, String linear) {
        latex = LatexGen.toLatex(formula);
        caption = linear;
        stale = false;
        render();
    }

    /** Масштаб формулы (1 — 100%): формула и подпись перерисовываются крупнее или мельче. */
    public void setScale(double value) {
        if (value == scale) return;
        scale = value;
        render();
    }

    /** Цвета бумаги и формулы — из текущей темы. */
    void refreshTheme() {
        setBackground(Theme.paper());
        render();
    }

    /** Описание перестало разбираться: формула остаётся, но бледнеет. */
    public void markStale() {
        stale = true;
        repaint();
    }

    /** Убирает формулу и подпись. */
    public void clear() {
        latex = "";
        caption = "";
        render();
    }

    /** Линейная запись из подписи. */
    public String getCaptionText() {
        return caption;
    }

    /** Кегль формулы с учётом масштаба. */
    float formulaSize() {
        return (float) (FORMULA_SIZE * scale);
    }

    private Font captionFont() {
        Font base = javax.swing.UIManager.getFont("Label.font");
        if (base == null) base = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
        return base.deriveFont((float) (CAPTION_SIZE * scale));
    }

    private void render() {
        icon = null;
        notice = null;
        if (!latex.isBlank()) {
            try {
                icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_DISPLAY, formulaSize());
                icon.setForeground(Theme.ink());
            } catch (RuntimeException e) {
                notice = "Эту формулу не удалось нарисовать"; // подпись остаётся
            }
        }
        repaint();
    }

    /** Высота полосы подписи при данной ширине панели. */
    int captionHeight(int panelWidth) {
        if (caption.isBlank()) return 0;
        FontMetrics metrics = getFontMetrics(captionFont());
        return wrap(caption, metrics, panelWidth - 2 * PAD).size() * metrics.getHeight() + PAD;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0;
        Color paper = Theme.paper();
        g.setColor(paper);
        g.fillRect(0, 0, getWidth(), getHeight());

        int capHeight = captionHeight(getWidth());
        Graphics2D area = (Graphics2D) g.create();
        paintFormula(area, getHeight() - capHeight);
        area.dispose();

        if (capHeight > 0) {
            Font font = captionFont();
            FontMetrics metrics = g.getFontMetrics(font);
            int line = metrics.getHeight();
            g.setFont(font);
            g.setColor(Theme.label());
            int y = getHeight() - capHeight + PAD / 2 + metrics.getAscent();
            for (String s : wrap(caption, metrics, getWidth() - 2 * PAD)) {
                g.drawString(s, PAD, y);
                y += line;
            }
        }
    }

    /** Рисует формулу по центру области высотой areaHeight (без полосы подписи). */
    private void paintFormula(Graphics2D g, int areaHeight) {
        if (icon == null) {
            if (notice != null) {
                g.setFont(captionFont());
                g.setColor(Theme.label());
                g.drawString(notice, PAD, PAD + g.getFontMetrics().getAscent());
            }
            return;
        }
        // длинная формула уменьшается, чтобы влезть в панель
        double fit = Math.min((double) (getWidth() - 2 * PAD) / icon.getIconWidth(),
                (double) (areaHeight - 2 * PAD) / icon.getIconHeight());
        double fitScale = Math.max(0.05, Math.min(1d, fit));
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(fitScale, fitScale);
        // paintIcon принимает левый верхний угол рамки формулы
        int x = Math.max(PAD, (int) ((getWidth() / fitScale - icon.getIconWidth()) / 2));
        int y = Math.max(PAD, (int) ((areaHeight / fitScale - icon.getIconHeight()) / 2));
        icon.setForeground(stale ? Theme.staleInk() : Theme.ink());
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

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(340, 220);
    }
}
