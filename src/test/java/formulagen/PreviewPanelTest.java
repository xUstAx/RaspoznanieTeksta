package formulagen;

import javafx.scene.image.PixelReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// проверки панели предпросмотра: формула рисуется, подпись стоит под ней
class PreviewPanelTest {

    private static final int WIDTH = 400;
    private static final int HEIGHT = 300;

    private Theme.Preset preset;

    // «Пустые» пиксели здесь считаются белыми — это верно для светлого пресета, а не для выбранного в программе
    @BeforeEach
    void светлый_пресет() {
        preset = Theme.current();
        Fx.run(() -> Theme.apply(Theme.DEFAULT, false));
    }

    @AfterEach
    void вернуть_пресет() {
        Fx.run(() -> Theme.apply(preset, false));
    }

    private static PreviewPanel shown(String description) {
        PreviewPanel panel = new PreviewPanel();
        Fx.scene(panel, WIDTH, HEIGHT);
        Ast.Row formula = Parser.parse(description);
        panel.showFormula(formula, MathMlGen.toLinear(formula));
        Fx.place(panel.getScene());
        return panel;
    }

    // пиксели панели (сцена снимается в память, без экрана)
    private static int[] paint(PreviewPanel panel) {
        PixelReader reader = panel.getScene().snapshot(null).getPixelReader();
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) pixels[y * WIDTH + x] = reader.getArgb(x, y) & 0xFFFFFF;
        }
        return pixels;
    }

    // непустые пиксели в строках [from, to)
    private static long ink(int[] pixels, int from, int to) {
        long n = 0;
        for (int y = from; y < to; y++) {
            for (int x = 0; x < WIDTH; x++) {
                if (pixels[y * WIDTH + x] != 0xFFFFFF) n++;
            }
        }
        return n;
    }

    // самый тёмный непустой пиксель в строках [from, to)
    private static int darkest(int[] pixels, int from, int to) {
        int min = 255;
        for (int y = from; y < to; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int p = pixels[y * WIDTH + x] & 0xFF;
                if (p != 255) min = Math.min(min, p);
            }
        }
        return min;
    }

    @Test
    void формула_рисуется_а_подпись_стоит_под_ней() {
        Fx.run(() -> {
            PreviewPanel panel = shown("frac{-b pm sqrt{b^2 - 4ac}}{2a}");
            assertEquals("(−b±sqrt(b^{2}−4ac))/(2a)", panel.getCaptionText());
            int[] img = paint(panel);
            int capTop = HEIGHT - panel.captionHeight(WIDTH);
            assertTrue(capTop > 0 && capTop < HEIGHT, "нет полосы подписи");
            assertTrue(ink(img, 0, capTop) > 500, "формула не нарисована");
            assertTrue(ink(img, capTop, HEIGHT) > 50, "подпись не нарисована");
        });
    }

    @Test
    void разные_формулы_дают_разные_картинки() {
        Fx.run(() -> {
            long a = ink(paint(shown("x + 1")), 0, HEIGHT);
            long b = ink(paint(shown("frac{a}{b}")), 0, HEIGHT);
            assertTrue(a > 0 && b > 0 && a != b);
        });
    }

    @Test
    void длинная_формула_и_подпись_влезают_в_панель() {
        Fx.run(() -> {
            PreviewPanel panel = shown("frac{a + b + c + d + e + f + g + h + i + j + k}{x + y + z + u + v + w}");
            int capTop = HEIGHT - panel.captionHeight(WIDTH);
            assertTrue(ink(paint(panel), 0, capTop) > 500, "формула не нарисована");
            assertTrue(panel.captionHeight(120) > panel.captionHeight(400), "длинная подпись должна переноситься");
        });
    }

    @Test
    void бледность_и_очистка() {
        Fx.run(() -> {
            PreviewPanel panel = shown("x^2");
            int capTop = HEIGHT - panel.captionHeight(WIDTH);
            assertTrue(darkest(paint(panel), 0, capTop) < 100, "свежая формула должна быть чёрной");
            panel.markStale();
            assertTrue(darkest(paint(panel), 0, capTop) > 150, "после ошибки разбора формула должна бледнеть");
            panel.clear();
            assertEquals(0, ink(paint(panel), 0, HEIGHT));
            assertEquals("", panel.getCaptionText());
        });
    }
}
