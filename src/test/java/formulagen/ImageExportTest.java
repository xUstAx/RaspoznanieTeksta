package formulagen;

import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// формула картинкой: PNG пишется файлом (чёрным по белому, с полями и
// разрешением 300 dpi), AWT-картинка правильно уходит в JavaFX, в окне есть
// кнопки для Mathcad
class ImageExportTest {

    @Test
    void png_пишется_файлом_с_белым_фоном_и_разрешением_300_dpi() throws Exception {
        File file = Files.createTempFile("formula-", ".png").toFile();
        try {
            ImageExport.savePng(Parser.parse("frac{-b pm sqrt{b^2 - 4ac}}{2a}"), file);
            BufferedImage image = ImageIO.read(file);
            assertTrue(image.getWidth() > 100 && image.getHeight() > 60, "слишком маленькая картинка: "
                    + image.getWidth() + "x" + image.getHeight());
            // поля белые, формула чёрная и её не мало
            assertEquals(0xFFFFFF, image.getRGB(0, 0) & 0xFFFFFF);
            assertEquals(0xFFFFFF, image.getRGB(image.getWidth() - 1, image.getHeight() - 1) & 0xFFFFFF);
            int dark = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    if ((image.getRGB(x, y) & 0xFF) < 64) dark++;
                }
            }
            assertTrue(dark > 500, "формула почти пустая: " + dark);
            // разрешение записано: 300 точек на дюйм
            ImageReader reader = ImageIO.getImageReadersByFormatName("png").next();
            try (ImageInputStream in = ImageIO.createImageInputStream(file)) {
                reader.setInput(in);
                String perMeter = null;
                for (Node n = reader.getImageMetadata(0).getAsTree("javax_imageio_png_1.0").getFirstChild();
                     n != null; n = n.getNextSibling()) {
                    if (n.getNodeName().equals("pHYs")) perMeter = n.getAttributes().getNamedItem("pixelsPerUnitXAxis").getNodeValue();
                }
                assertEquals(String.valueOf(Math.round(300 / 0.0254)), perMeter);
            }
        } finally {
            file.delete();
        }
    }

    @Test
    void awt_картинка_переходит_в_javafx_с_альфой() {
        Fx.run(() -> {
            BufferedImage paper = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
            paper.setRGB(0, 0, 0xFFFFFF);
            paper.setRGB(1, 1, 0xFF0000); // красный пиксель
            PixelReader reader = FormulaImage.toFx(paper).getPixelReader();
            assertEquals(0xFFFFFFFF, reader.getArgb(0, 0), "белый непрозрачный");
            assertEquals(0xFFFF0000, reader.getArgb(1, 1), "красный остался красным");
            // прозрачная картинка: невидимые пиксели остаются прозрачными, а формула видима
            Image fx = FormulaImage.toFx(FormulaImage.render("x", 10, java.awt.Color.BLACK));
            PixelReader transparent = fx.getPixelReader();
            assertEquals(0, transparent.getArgb(0, 0) >>> 24);
            boolean ink = false;
            for (int y = 0; y < (int) fx.getHeight(); y++) {
                for (int x = 0; x < (int) fx.getWidth(); x++) ink |= (transparent.getArgb(x, y) >>> 24) > 0;
            }
            assertTrue(ink, "формула исчезла при переносе в JavaFX");
        });
    }

    @Test
    void порция_буфера_отдаёт_рисунок_и_текстовую_запись() throws Exception {
        BufferedImage picture = ImageExport.paper(Parser.parse("frac{a}{b}"));
        Transferable portion = ImageExport.picture(picture, "a/b");
        assertTrue(portion.isDataFlavorSupported(DataFlavor.imageFlavor));
        assertSame(picture, portion.getTransferData(DataFlavor.imageFlavor));
        assertEquals("a/b", portion.getTransferData(DataFlavor.stringFlavor), "в блокнот вставится текст, а не пустота");
        assertThrows(UnsupportedFlavorException.class, () -> portion.getTransferData(new DataFlavor("text/html; class=java.lang.String")));
        assertTrue(picture.getWidth() > 40 && picture.getHeight() > 30, picture.getWidth() + "x" + picture.getHeight());
    }

    @Test
    void в_окне_есть_кнопки_для_png_и_mathcad() {
        Fx.run(() -> {
            Main main = new Main(false);
            List<String> captions = Fx.all(main.wordBar, n -> n instanceof TileButton).stream()
                    .map(n -> ((TileButton) n).caption()).toList();
            assertEquals(List.of("Вставить в Word", "Открыть в Word", "Копировать как текст",
                    "Сохранить PNG", "Копировать рисунок", "В Mathcad"), captions);
            // рисунки (PNG и буфер) — отдельная группа, чтобы их не путали с кнопкой Mathcad
            assertEquals(List.of("Word", "В рисунок", "Mathcad"), main.wordBarGroups());
            ImageExport.findMathcad(); // поиск Mathcad не падает, даже если его нет
        });
    }
}
