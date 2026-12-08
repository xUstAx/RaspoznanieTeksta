package formulagen;

import net.sourceforge.jeuclid.LayoutContext;
import net.sourceforge.jeuclid.context.LayoutContextImpl;
import net.sourceforge.jeuclid.layout.JEuclidView;
import org.w3c.dom.Document;

import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/**
 * Динамический просмотр формулы слева: рендер MathML (JEuclid).
 * Если библиотека недоступна — показывает линейную запись и исходник MathML.
 */
public class PreviewPanel extends JComponent {

    private JEuclidView view;
    private float viewW;
    private float viewH;

    private final JTextPane fallback = new JTextPane();
    private boolean useFallback;

    public PreviewPanel() {
        setBackground(Color.WHITE);
        setOpaque(true);
        fallback.setEditable(false);
        fallback.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        try {
            Class.forName("net.sourceforge.jeuclid.layout.JEuclidView");
        } catch (Throwable t) {
            enableFallback();
        }
    }

    /** Обновляет просмотр формулой из MathML. */
    public void showMathMl(String mathMl, String linear) {
        if (useFallback) {
            fallback.setText("Формула (линейная запись):\n" + linear
                    + "\n\nMathML:\n" + mathMl);
            return;
        }
        try {
            Document doc = DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder()
                    .parse(new ByteArrayInputStream(mathMl.getBytes(StandardCharsets.UTF_8)));
            LayoutContext ctx = LayoutContextImpl.getDefaultLayoutContext();
            view = new JEuclidView(doc, ctx, null);
            viewW = view.getWidth();
            viewH = view.getAscentHeight() + view.getDescentHeight();
            revalidate();
            repaint();
        } catch (Throwable t) {
            enableFallback();
            showMathMl(mathMl, linear);
        }
    }

    private void enableFallback() {
        useFallback = true;
        setLayout(new BorderLayoutAdapter());
        add(new JScrollPane(fallback));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0;
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, getWidth(), getHeight());
        if (view == null) return;
        try {
            double scale = 2.0; // для чёткости на высоком DPI
            g.scale(scale, scale);
            double x = Math.max(8, (getWidth() / scale - viewW) / 2);
            double y = Math.max(8, (getHeight() / scale - viewH) / 2);
            view.draw(g, (float) x, (float) (y + view.getAscentHeight()));
        } catch (Throwable ignored) {
            // не роняем перерисовку
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(340, 220);
    }

    /** Узкая заглушка BorderLayout, чтобы не тащить импорт в свинг-код выше. */
    private static final class BorderLayoutAdapter extends java.awt.BorderLayout {}
}
