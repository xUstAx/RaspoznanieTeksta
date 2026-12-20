package raspoznanieteksta;

import java.io.BufferedReader;
import java.awt.Point;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Мост в Windows-распознаватель рукописного ввода (Microsoft.Ink,
 * RecognizerContext — тот же стек Tablet PC, что стоит за Ink to Math
 * в Office). Работает БЕЗ окна: штрихи холста передаются движку через
 * PowerShell, назад возвращаются метки по каждому штриху и общая строка.
 *
 * Качество меток на «сырых» штрихах умеренное — используется как
 * дополнительное мнение, а не как основной источник.
 */
public final class WindowsInkBridge {

    /** Результат прогона Windows-распознавателя. */
    public static final class InkResult {
        /** Метка каждого штриха по индексу (может отсутствовать). */
        public final Map<Integer, String> strokeLabels;
        /** Общая распознанная строка по всем штрихам сразу. */
        public final String fullText;
        public final boolean ok;
        public final String error;

        InkResult(Map<Integer, String> strokeLabels, String fullText,
                  boolean ok, String error) {
            this.strokeLabels = strokeLabels;
            this.fullText = fullText;
            this.ok = ok;
            this.error = error;
        }
    }

    private WindowsInkBridge() {}

    /** Путь к Microsoft.Ink.dll (Tablet PC API). */
    public static Path findInkDll() {
        Path p = Paths.get("C:\\Program Files\\Common Files\\Microsoft Shared\\INK\\Microsoft.Ink.dll");
        return Files.isRegularFile(p) ? p : null;
    }

    /** Есть ли на машине Windows-движок рукописного ввода. */
    public static boolean available() {
        return findInkDll() != null;
    }

    /**
     * Прогоняет штрихи через Windows RecognizerContext.
     *
     * @param strokes полилинии (координаты холста)
     * @param width   ширина холста
     * @param height  высота холста
     */
    public static InkResult recognize(List<ImageProcessor.Polyline> strokes,
                                      int width, int height) {
        if (!available()) {
            return new InkResult(new HashMap<>(), "", false,
                    "Microsoft.Ink.dll не найдена");
        }
        Path inkFile = null, outFile = null;
        try {
            Path inkDir = Paths.get("ink");
            Files.createDirectories(inkDir);
            inkFile = Files.createTempFile(inkDir, "strokes-", ".json");
            outFile = Files.createTempFile(inkDir, "result-", ".txt");
            writeStrokesJson(inkFile, strokes);

            Path ps = Paths.get("ink", "recognize.ps1");
            if (!Files.isRegularFile(ps)) {
                ps = Paths.get("ink", "recognize.ps1");
            }
            Process p = new ProcessBuilder("powershell", "-NoProfile",
                    "-ExecutionPolicy", "Bypass", "-File", ps.toAbsolutePath().toString(),
                    "-InkFile", inkFile.toAbsolutePath().toString(),
                    "-OutFile", outFile.toAbsolutePath().toString())
                    .redirectErrorStream(true)
                    .start();
            p.waitFor();

            Map<Integer, String> labels = new HashMap<>();
            String full = "";
            for (String line : Files.readAllLines(outFile, StandardCharsets.UTF_8)) {
                if (line.startsWith("FULL=")) {
                    full = line.substring(5);
                } else if (line.startsWith("STROKE ")) {
                    String[] parts = line.substring(7).split(" ", 2);
                    if (parts.length == 2) {
                        labels.put(Integer.parseInt(parts[0]), parts[1]);
                    }
                }
            }
            return new InkResult(labels, full, true, "");
        } catch (Exception ex) {
            return new InkResult(new HashMap<>(), "", false, ex.getMessage());
        } finally {
            try {
                if (inkFile != null) Files.deleteIfExists(inkFile);
                if (outFile != null) Files.deleteIfExists(outFile);
            } catch (IOException ignored) {
            }
        }
    }

    private static void writeStrokesJson(Path file,
                                         List<ImageProcessor.Polyline> strokes) throws Exception {
        StringBuilder sb = new StringBuilder("[");
        boolean firstStroke = true;
        for (ImageProcessor.Polyline pl : strokes) {
            if (!firstStroke) sb.append(",");
            firstStroke = false;
            sb.append("{\"pts\":[");
            boolean firstPt = true;
            for (Point p : pl.points) {
                if (!firstPt) sb.append(",");
                firstPt = false;
                sb.append("[").append(p.x).append(",").append(p.y).append("]");
            }
            sb.append("]}");
        }
        sb.append("]");
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }
}
