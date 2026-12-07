package raspoznanieteksta;

import java.io.BufferedReader;
import java.awt.Point;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Мост в Windows-распознаватель рукописного ввода (Microsoft.Ink,
 * RecognizerContext — тот же стек Tablet PC, что стоит за Ink to Math
 * в Office). Работает БЕЗ окна: штрихи холста передаются движку,
 * назад возвращаются метки.
 *
 * Хост — постоянный скрытый процесс PowerShell (ink\host.ps1, запускается
 * через wscript + ink-host.vbs, WindowStyle 0): библиотека грузится один раз,
 * запросы и ответы идут через файлы ink\req.json → ink\resp.txt. На каждый
 * глиф не создаётся ни процесс, ни окно консоли. Если хост не запустился,
 * «строковый» запрос падает обратно на разовый вызов recognize.ps1.
 */
public final class WindowsInkBridge {

    /** Результат прогона Windows-распознавателя по ВСЕМ штрихам (op=line). */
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

    /** Результат распознавания ОДНОГО глифа (op=glyph): штрихи как один символ. */
    public static final class GlyphResult {
        /** Метка глифа (пустая, если распознаватель не предложил ничего). */
        public final String label;
        /** Топ-альтернативы (первая — label; без уверенностей). */
        public final List<String> alternatives;
        public final boolean ok;
        public final String error;

        GlyphResult(String label, List<String> alternatives, boolean ok, String error) {
            this.label = label;
            this.alternatives = alternatives;
            this.ok = ok;
            this.error = error;
        }
    }

    private WindowsInkBridge() {}

    /** Растёт с каждым запросом; id в ответе должен совпасть. */
    private static long requestCounter = 0;

    /** Путь к Microsoft.Ink.dll (Tablet PC API). */
    public static Path findInkDll() {
        Path p = Paths.get("C:\\Program Files\\Common Files\\Microsoft Shared\\INK\\Microsoft.Ink.dll");
        return Files.isRegularFile(p) ? p : null;
    }

    /** Есть ли на машине Windows-движок рукописного ввода. */
    public static boolean available() {
        return findInkDll() != null;
    }

    private static Path inkDir() {
        return Paths.get("ink");
    }

    /**
     * Распознаёт ОДИН глиф: переданные штрихи подаются в RecognizerContext
     * как один символ (буква из нескольких штрихов, склеенный радикал).
     * Возвращает топ-метку и альтернативы.
     */
    public static synchronized GlyphResult recognizeGlyph(List<ImageProcessor.Polyline> strokes,
                                                          int canvasWidth, int canvasHeight) {
        if (!available()) {
            return new GlyphResult("", List.of(), false, "Microsoft.Ink.dll не найдена");
        }
        if (strokes == null || strokes.isEmpty()) {
            return new GlyphResult("", List.of(), false, "нет штрихов");
        }
        if (!ensureHost()) {
            return new GlyphResult("", List.of(), false, "хост Windows Ink не запустился");
        }
        try {
            long id = ++requestCounter;
            if (!request(reqFor(id, "glyph", strokes, canvasWidth, canvasHeight), id)) {
                return new GlyphResult("", List.of(), false, "хост не ответил (таймаут)");
            }
            return parseGlyphResponse(id);
        } catch (Exception ex) {
            return new GlyphResult("", List.of(), false, ex.getMessage());
        }
    }

    /**
     * Прогоняет ВСЕ штрихи через Windows RecognizerContext: общая строка +
     * метка каждого штриха отдельно. Идёт через постоянный хост; при недоступности
     * хоста — разовый вызов recognize.ps1 (старый путь).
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
        if (strokes == null || strokes.isEmpty()) {
            return new InkResult(new HashMap<>(), "", false, "нет штрихов");
        }
        // постоянный хост: без нового процесса
        if (ensureHost()) {
            try {
                long id = ++requestCounter;
                if (request(reqFor(id, "line", strokes, width, height), id)) {
                    InkResult r = parseLineResponse(id);
                    if (r.ok) return r;
                }
            } catch (Exception ignored) {
                // падаем на разовый вызов
            }
        }
        return recognizeOneShot(strokes, width, height);
    }

    /** Разовый вызов recognize.ps1 — резервный путь (новый процесс на запрос). */
    private static InkResult recognizeOneShot(List<ImageProcessor.Polyline> strokes,
                                              int canvasWidth, int canvasHeight) {
        Path inkFile = null, outFile = null;
        try {
            Path inkDir = inkDir();
            Files.createDirectories(inkDir);
            inkFile = Files.createTempFile(inkDir, "strokes-", ".json");
            outFile = Files.createTempFile(inkDir, "result-", ".txt");
            writeStrokesJson(inkFile, strokes, canvasWidth, canvasHeight);

            Path ps = Paths.get("ink", "recognize.ps1");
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

    // ============ постоянный хост ============

    private static final long HOST_WARMUP_MS = 10_000;
    private static final long REQUEST_TIMEOUT_MS = 6_000;
    private static final long HEARTBEAT_MAX_AGE_MS = 4_000;

    /** Жив ли хост (метка host.alive свежая); если нет — запускает скрыто. */
    private static boolean ensureHost() {
        if (hostAlive()) return true;
        try {
            Path dir = inkDir();
            Files.createDirectories(dir);
            // мусор от прошлого прогона
            Files.deleteIfExists(dir.resolve("req.json"));
            Files.deleteIfExists(dir.resolve("resp.txt"));

            // PID процесса Java: хост завершится сам, когда приложение закроется
            Files.writeString(dir.resolve("host.ppid"),
                    Long.toString(ProcessHandle.current().pid()));

            // VBS-обёртка: wscript не создаёт консоли, WindowStyle 0 — окно скрыто
            Path vbs = dir.resolve("ink-host.vbs");
            Path ps = dir.resolve("host.ps1").toAbsolutePath();
            String line = "CreateObject(\"WScript.Shell\").Run \"powershell"
                    + " -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"\""
                    + ps + "\"\"\", 0, False\r\n";
            Files.writeString(vbs, line);

            new ProcessBuilder("wscript.exe", vbs.toAbsolutePath().toString()).start();

            long deadline = System.currentTimeMillis() + HOST_WARMUP_MS;
            while (System.currentTimeMillis() < deadline) {
                if (hostAlive()) return true;
                Thread.sleep(100);
            }
            return false;
        } catch (Exception ex) {
            return false;
        }
    }

    private static boolean hostAlive() {
        try {
            Path alive = inkDir().resolve("host.alive");
            if (!Files.isRegularFile(alive)) return false;
            long ts = Long.parseLong(Files.readString(alive).trim());
            return System.currentTimeMillis() - ts <= HEARTBEAT_MAX_AGE_MS;
        } catch (Exception ex) {
            return false;
        }
    }

    /** Запрос: temp-файл + атомарный move, чтобы хост не прочитал недописанный JSON. */
    private static Path reqFor(long id, String op, List<ImageProcessor.Polyline> strokes,
                               int canvasWidth, int canvasHeight)
            throws IOException {
        Path dir = inkDir();
        StringBuilder sb = new StringBuilder("{\"id\":").append(id)
                .append(",\"op\":\"").append(op)
                .append("\",\"canvasW\":").append(Math.max(canvasWidth, 1))
                .append(",\"canvasH\":").append(Math.max(canvasHeight, 1))
                .append(",\"strokes\":[");
        boolean first = true;
        for (ImageProcessor.Polyline pl : strokes) {
            if (!first) sb.append(",");
            first = false;
            sb.append("{\"pts\":[");
            boolean firstPt = true;
            for (Point p : pl.points) {
                if (!firstPt) sb.append(",");
                firstPt = false;
                sb.append("[").append(p.x).append(",").append(p.y).append("]");
            }
            sb.append("]}");
        }
        sb.append("]}");
        Path tmp = Files.createTempFile(dir, "req-", ".tmp");
        Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
        return tmp;
    }

    /** Отправляет запрос и ждёт ответ с тем же id; возвращает true или false (таймаут). */
    private static boolean request(Path tmpReq, long expectedId)
            throws IOException, InterruptedException {
        Path req = inkDir().resolve("req.json");
        Path resp = inkDir().resolve("resp.txt");
        Files.deleteIfExists(resp);
        try {
            try {
                Files.move(tmpReq, req,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmpReq, req, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmpReq);
        }

        long deadline = System.currentTimeMillis() + REQUEST_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            if (Files.isRegularFile(resp)) {
                List<String> lines = Files.readAllLines(resp, StandardCharsets.UTF_8);
                Long id = idOf(lines);
                if (id != null) {
                    if (id == expectedId) {
                        return true;
                    }
                    // мусор от прежнего запроса — убираем и ждём свой ответ
                    Files.deleteIfExists(resp);
                }
            }
            Thread.sleep(25);
        }
        return false;
    }

    private static Long idOf(List<String> lines) {
        for (String line : lines) {
            if (line.startsWith("ID=")) {
                try {
                    return Long.parseLong(line.substring(3).trim());
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static GlyphResult parseGlyphResponse(long id) throws IOException {
        Path resp = inkDir().resolve("resp.txt");
        String label = "";
        List<String> alts = new ArrayList<>();
        String err = "хост не ответил";
        for (String line : Files.readAllLines(resp, StandardCharsets.UTF_8)) {
            if (line.startsWith("LABEL=")) {
                label = line.substring(6);
            } else if (line.startsWith("ALT ")) {
                String[] parts = line.substring(4).split(" ", 2);
                if (parts.length == 2) alts.add(parts[1]);
            } else if (line.startsWith("ERROR=")) {
                err = line.substring(6);
            }
        }
        Files.deleteIfExists(resp);
        if (alts.isEmpty() || !alts.get(0).equals(label)) {
            if (!label.isEmpty()) alts.add(0, label);
        }
        boolean ok = !label.isEmpty();
        return new GlyphResult(label, alts, ok, ok ? "" : err);
    }

    private static InkResult parseLineResponse(long id) throws IOException {
        Path resp = inkDir().resolve("resp.txt");
        Map<Integer, String> labels = new HashMap<>();
        String full = "";
        String err = "";
        boolean ok = false;
        for (String line : Files.readAllLines(resp, StandardCharsets.UTF_8)) {
            if (line.startsWith("FULL=")) {
                full = line.substring(5);
                ok = true;
            } else if (line.startsWith("STROKE ")) {
                String[] parts = line.substring(7).split(" ", 2);
                if (parts.length == 2) {
                    labels.put(Integer.parseInt(parts[0]), parts[1]);
                }
            } else if (line.startsWith("ERROR=")) {
                err = line.substring(6);
            }
        }
        Files.deleteIfExists(resp);
        return new InkResult(labels, full, ok, ok ? "" : err);
    }

    private static void writeStrokesJson(Path file, List<ImageProcessor.Polyline> strokes,
                                         int canvasWidth, int canvasHeight) throws Exception {
        StringBuilder sb = new StringBuilder("{\"canvasW\":").append(Math.max(canvasWidth, 1))
                .append(",\"canvasH\":").append(Math.max(canvasHeight, 1))
                .append(",\"strokes\":[");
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
        sb.append("]}");
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }
}
