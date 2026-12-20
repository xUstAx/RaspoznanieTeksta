package raspoznanieteksta;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Живое зеркало холста для Windows Ink: показывает СОДЕРЖИМОЕ ink-окна хоста —
 * холст воспроизводится в области письма 880×560 ЕДИНЫМ масштабом (та же
 * формула, что в ink/host.ps1), поэтому зеркало — честная картинка того,
 * что получает RecognizerContext. Рядом со штрихом — его метка от движка.
 */
public class InkMirrorPanel extends JPanel {

    private static final Color INK = new Color(0x1B, 0x4F, 0x9C);
    private static final Color LABEL = new Color(0x0B, 0x7A, 0x35);
    private static final Color EMPTY = new Color(0x8A, 0x94, 0xA0);
    private static final Color AREA = new Color(0xD9, 0xE2, 0xEF);
    /** Область письма ink-окна хоста (ink/host.ps1): WA_W × WA_H. */
    public static final int WINDOW_W = 880;
    public static final int WINDOW_H = 560;
    private static final int PAD = 8;

    private List<ImageProcessor.Polyline> strokes = List.of();
    private Map<Integer, String> labels = new HashMap<>();
    private int canvasW = 1, canvasH = 1;
    /** Масштаб воспроизведения холста в ink-окне (для подписи). */
    private double windowScale = 1.0;

    public InkMirrorPanel() {
        setOpaque(false);
        setPreferredSize(new Dimension(190, 220));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 300));
        setToolTipText("Содержимое скрытого ink-окна Windows (область письма "
                + WINDOW_W + "×" + WINDOW_H + "): штрихи холста, воспроизведённые "
                + "единым масштабом, и их метки от RecognizerContext");
    }

    /** Обновляет картинку: штрихи холста + метки Windows Ink + размер холста. */
    public void update(List<ImageProcessor.Polyline> strokes, Map<Integer, String> labels,
                       int canvasWidth, int canvasHeight) {
        this.strokes = strokes == null ? List.of() : strokes;
        this.labels = labels == null ? new HashMap<>() : labels;
        this.canvasW = Math.max(canvasWidth, 1);
        this.canvasH = Math.max(canvasHeight, 1);
        this.windowScale = Math.min((double) WINDOW_W / canvasW, (double) WINDOW_H / canvasH);
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);

        int w = Math.max(getWidth(), 1), h = Math.max(getHeight(), 1);

        if (strokes.isEmpty()) {
            g.setColor(EMPTY);
            g.setFont(g.getFont().deriveFont(Font.PLAIN, 11f));
            g.drawString("холст пуст", PAD, PAD + 12);
            g.dispose();
            return;
        }

        // масштаб окна в панель: показываем окно целиком, чтобы картинка
        // соответствовала тому, что видит распознаватель
        double fit = Math.min((w - 2.0 * PAD) / WINDOW_W, (h - 2.0 * PAD) / WINDOW_H);
        int winW = (int) Math.round(WINDOW_W * fit), winH = (int) Math.round(WINDOW_H * fit);
        int winX = (w - winW) / 2, winY = (h - winH) / 2;

        // рамка области письма
        g.setColor(AREA);
        g.drawRect(winX, winY, winW, winH);

        // штрихи: холст -> окно (единый масштаб, как в host.ps1) -> панель
        double cx = winX + winW / 2.0, cy = winY + winH / 2.0;
        g.setFont(g.getFont().deriveFont(Font.BOLD, 11f));
        for (int i = 0; i < strokes.size(); i++) {
            ImageProcessor.Polyline pl = strokes.get(i);
            if (pl.points.isEmpty()) continue;

            g.setColor(INK);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            java.awt.Point prev = null;
            for (java.awt.Point p : pl.points) {
                int x = (int) Math.round(cx + (p.x - canvasW / 2.0) * windowScale * fit);
                int y = (int) Math.round(cy + (p.y - canvasH / 2.0) * windowScale * fit);
                if (prev != null) g.drawLine(prev.x, prev.y, x, y);
                else if (pl.points.size() == 1) g.fillOval(x - 2, y - 2, 4, 4);
                prev = new java.awt.Point(x, y);
            }

            // метка от Windows Ink — у начала штриха
            String label = labels.get(i);
            if (label != null && !label.isEmpty()) {
                g.setColor(LABEL);
                java.awt.Point first = pl.points.get(0);
                g.drawString(label,
                        (int) Math.round(cx + (first.x - canvasW / 2.0) * windowScale * fit) - 3,
                        (int) Math.round(cy + (first.y - canvasH / 2.0) * windowScale * fit) - 4);
            }
        }

        // подпись масштаба
        g.setColor(EMPTY);
        g.setFont(g.getFont().deriveFont(Font.PLAIN, 10f));
        String cap = String.format("×%.2f из холста %d×%d", windowScale, canvasW, canvasH);
        g.drawString(cap, PAD, h - 4);
        g.dispose();
    }
}
