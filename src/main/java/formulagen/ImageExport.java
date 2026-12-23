package formulagen;

import javafx.stage.FileChooser;
import javafx.stage.Stage;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.prefs.Preferences;
import java.util.stream.Stream;

// формула картинкой: сохранить в PNG, положить рисунок в буфер обмена, открыть
// Mathcad. Mathcad не понимает ни LaTeX ни MathML, так что формула идёт туда
// рисунком — в открытом Mathcad достаточно нажать Ctrl+V, либо там же
// Вставка → Рисунок и выбрать сохранённый PNG
final class ImageExport {

    // кегль формулы в картинке: крупнее чем в предпросмотре, чтоб в документе не мылилась
    private static final float SIZE = 60f;
    private static final int PAD = 12;
    // разрешение которое записывается в PNG: по нему Word и Mathcad Prime понимают какого размера показывать рисунок
    private static final int DPI = 300;

    private static final Preferences PREFS = Preferences.userNodeForPackage(Main.class);

    private ImageExport() {}

    // пишет формулу в PNG (чёрным по белому, с полями, 300 dpi)
    static void savePng(Ast.Row formula, File file) throws IOException {
        BufferedImage image = paper(formula);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
        IIOMetadata metadata = writer.getDefaultImageMetadata(new ImageTypeSpecifier(image), null);
        IIOMetadataNode phys = new IIOMetadataNode("pHYs");
        String perMeter = String.valueOf(Math.round(DPI / 0.0254));
        phys.setAttribute("pixelsPerUnitXAxis", perMeter);
        phys.setAttribute("pixelsPerUnitYAxis", perMeter);
        phys.setAttribute("unitSpecifier", "meter");
        IIOMetadataNode tree = new IIOMetadataNode("javax_imageio_png_1.0");
        tree.appendChild(phys);
        metadata.mergeTree("javax_imageio_png_1.0", tree);
        try (var out = ImageIO.createImageOutputStream(file)) {
            writer.setOutput(out);
            writer.write(metadata, new IIOImage(image, null, metadata), null);
        } finally {
            writer.dispose();
        }
    }

    // рисунок формулы в буфер обмена (тем же путём, что и формула для Word) — после этого в Mathcad достаточно Ctrl+V
    static void copy(Ast.Row formula) {
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(picture(paper(formula), MathMlGen.toLinear(formula)), null);
    }

    // порция буфера обмена: рисунок — для Mathcad и прочих программ, текстовая запись — для блокнота
    static Transferable picture(BufferedImage image, String plainText) {
        return new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[]{DataFlavor.imageFlavor, DataFlavor.stringFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor flavor) {
                return flavor.match(DataFlavor.imageFlavor) || flavor.match(DataFlavor.stringFlavor);
            }

            @Override
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (flavor.match(DataFlavor.imageFlavor)) return image;
                if (flavor.match(DataFlavor.stringFlavor)) return plainText;
                throw new UnsupportedFlavorException(flavor);
            }
        };
    }

    // текст в буфер обмена
    static void copyText(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    static BufferedImage paper(Ast.Row formula) {
        return FormulaImage.onPaper(LatexGen.toLatex(formula), SIZE, PAD);
    }

    // запускает Mathcad. если программа не нашлась сама — один раз спрашивает
    // где она лежит и запоминает путь. возращает что дописать в строку состояния
    static String openMathcad(Stage stage) {
        Path exe = findMathcad();
        if (exe == null && stage != null) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Где программа Mathcad?");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Программа Mathcad", "*.exe"));
            File picked = chooser.showOpenDialog(stage);
            if (picked != null) {
                PREFS.put("mathcad", picked.getPath());
                exe = picked.toPath();
            }
        }
        if (exe == null) return " Программа не нашлась: вставьте рисунок в уже открытый Mathcad (Ctrl+V).";
        try {
            new ProcessBuilder(exe.toString()).start();
            return " Mathcad открывается.";
        } catch (IOException e) {
            return " Mathcad не запустился (" + e.getMessage() + ") — вставьте рисунок в открытый (Ctrl+V).";
        }
    }

    // Mathcad.exe или MathcadPrime.exe: путь что пользователь указал раньше, потом Program Files
    static Path findMathcad() {
        String saved = PREFS.get("mathcad", null);
        if (saved != null && Files.isRegularFile(Paths.get(saved))) return Paths.get(saved);
        List<Path> found = new ArrayList<>();
        for (String variable : new String[]{"ProgramFiles", "ProgramFiles(x86)"}) {
            String base = System.getenv(variable);
            if (base == null) continue;
            for (String folder : new String[]{"Mathcad", "PTC"}) {
                Path dir = Paths.get(base, folder);
                if (!Files.isDirectory(dir)) continue;
                try (Stream<Path> walk = Files.walk(dir)) {
                    walk.filter(p -> p.toString().endsWith(".exe"))
                            .filter(p -> p.getFileName().toString().toLowerCase().contains("mathcad"))
                            .filter(p -> !p.getFileName().toString().toLowerCase().contains("unins"))
                            .forEach(found::add);
                } catch (IOException ignored) {
                    // в эту папку не пускает — смотрим дальше
                }
            }
        }
        // из найдённых берём лежащий ближе к корню: рядом с Mathcad Prime лежат служебные exe с тем же словом в имени
        return found.stream().min(Comparator.comparingInt(Path::getNameCount)).orElse(null);
    }
}
