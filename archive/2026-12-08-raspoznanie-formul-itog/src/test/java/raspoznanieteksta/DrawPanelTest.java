package raspoznanieteksta;

import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ластик и выделение на модели штрихов: стёртое исчезает полностью. */
class DrawPanelTest {

    static int ink(BufferedImage img) {
        if (img == null) return 0;
        int c = 0;
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++)
                if (((img.getRGB(x, y) >>> 24) & 0xff) > 10) c++;
        return c;
    }

    static void drag(DrawPanel p, int type, int x, int y) {
        p.dispatchEvent(new MouseEvent(p, type, System.currentTimeMillis(),
                MouseEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
    }

    /** Готовая панель с нарисованной линией; возвращает количество чернил. */
    static DrawPanel line(int x1, int x2) throws Exception {
        AtomicReference<DrawPanel> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            DrawPanel p = new DrawPanel();
            p.setSize(400, 300);
            p.setTool(DrawPanel.Tool.PEN);
            ref.set(p);
        });
        DrawPanel p = ref.get();
        drag(p, MouseEvent.MOUSE_PRESSED, x1, 100);
        for (int x = x1 + 10; x <= x2; x += 10) drag(p, MouseEvent.MOUSE_DRAGGED, x, 100);
        drag(p, MouseEvent.MOUSE_RELEASED, x2, 100);
        return p;
    }

    @Test
    void penStrokeLeavesInk() throws Exception {
        DrawPanel p = line(50, 250);
        int before = ink(p.getImage());
        assertTrue(before > 500, "после рисования должны быть чернила: " + before);
    }

    @Test
    void eraserRemovesWholeStroke() throws Exception {
        DrawPanel p = line(50, 250);
        int before = ink(p.getImage());
        AtomicReference<DrawPanel> ref = new AtomicReference<>(p);
        SwingUtilities.invokeAndWait(() -> {
            p.setTool(DrawPanel.Tool.ERASER);
            drag(p, MouseEvent.MOUSE_PRESSED, 120, 100);
            for (int x = 130; x <= 180; x += 10) drag(p, MouseEvent.MOUSE_DRAGGED, x, 100);
            drag(p, MouseEvent.MOUSE_RELEASED, 190, 100);
        });
        assertNull(p.getImage(), "ластик коснулся линии — она удалена ЦЕЛИКОМ");
    }

    @Test
    void partialEraseKeepsOtherStrokes() throws Exception {
        // две линии; ластик трогает только первую
        AtomicReference<DrawPanel> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> ref.set(new DrawPanel()));
        DrawPanel p = ref.get();
        p.setSize(400, 300);
        drag(p, MouseEvent.MOUSE_PRESSED, 60, 100);
        for (int x = 70; x <= 130; x += 10) drag(p, MouseEvent.MOUSE_DRAGGED, x, 100);
        drag(p, MouseEvent.MOUSE_RELEASED, 130, 100);
        drag(p, MouseEvent.MOUSE_PRESSED, 220, 100);
        for (int x = 230; x <= 300; x += 10) drag(p, MouseEvent.MOUSE_DRAGGED, x, 100);
        drag(p, MouseEvent.MOUSE_RELEASED, 300, 100);
        int two = ink(p.getImage());

        p.setTool(DrawPanel.Tool.ERASER);
        drag(p, MouseEvent.MOUSE_PRESSED, 60, 100);
        for (int x = 70; x <= 125; x += 10) drag(p, MouseEvent.MOUSE_DRAGGED, x, 100);
        drag(p, MouseEvent.MOUSE_RELEASED, 130, 100);
        int remaining = ink(p.getImage());
        assertTrue(remaining > 200 && remaining < two - 200,
                "вторая линия должна остаться: было " + two + ", осталось " + remaining);
    }

    @Test
    void selectionDeleteRemovesWholeStrokes() throws Exception {
        DrawPanel p = line(50, 250);
        p.setTool(DrawPanel.Tool.SELECT);
        // выделение накрывает линию (y=100, x 50..250) целиком
        p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, 40, 80, 1, false));
        p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(), 0, 260, 120, 1, false));
        p.dispatchEvent(new MouseEvent(p, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, 260, 120, 1, false));
        p.deleteSelection();
        assertNull(p.getImage(), "Delete по выделению удаляет линию целиком");
    }
}
