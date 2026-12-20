package raspoznanieteksta;

import java.awt.Desktop;
import java.awt.Toolkit;
import javax.xml.transform.Result;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.File;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Мост в Word: MathML → OMML через офисный XSLT (MML2OMML.XSL — тот же
 * конвертер, которым Office превращает вставленный MathML в нативное
 * уравнение), сборка CF_HTML для буфера обмена и открытие результата в Word.
 */
public final class WordBridge {

    static {
        // офисный MML2OMML.XSL использует XPath с 11 группами, а JDK 17+
        // по умолчанию ограничивает их десятью — поднимаем лимит
        System.setProperty("jdk.xml.xpathExprGrpLimit", "10000");
        System.setProperty("jdk.xml.xpathExprOpLimit", "10000");
        System.setProperty("jdk.xml.xpathTotalOpLimit", "10000");
    }

    private WordBridge() {}

    /** Кандидаты на расположение MML2OMML.XSL (Office 14/15/16, x86 и x64). */
    static List<Path> xslCandidates() {
        List<Path> out = new ArrayList<>();
        String pf = System.getenv("ProgramFiles");
        String pf86 = System.getenv("ProgramFiles(x86)");
        String[] roots = {pf, pf86};
        String[] versions = {"Office16", "Office15", "Office14"};
        for (String root : roots) {
            if (root == null) continue;
            for (String v : versions) {
                out.add(Paths.get(root, "Microsoft Office", "root", v, "MML2OMML.XSL"));
                out.add(Paths.get(root, "Microsoft Office", v, "MML2OMML.XSL"));
            }
        }
        return out;
    }

    /** Первый найденный офисный конвертер MathML → OMML, либо null. */
    public static Path findMml2OmmlXsl() {
        for (Path p : xslCandidates()) {
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    /**
     * MathML → OMML через офисный XSLT. Возвращает фрагмент `<m:oMath>…</m:oMath>`
     * с объявленным пространством имён Office Math.
     */
    public static String mathMlToOmml(String mathMl) throws Exception {
        Path xsl = findMml2OmmlXsl();
        if (xsl == null) {
            throw new IllegalStateException("MML2OMML.XSL не найден (Office не установлен?)");
        }
        TransformerFactory tf = TransformerFactory.newInstance();
        Transformer t = tf.newTemplates(new StreamSource(xsl.toFile())).newTransformer();

        StringWriter sw = new StringWriter();
        t.transform(new StreamSource(new StringReader(mathMl)),
                new StreamResult(sw));
        String omml = sw.toString();

        int from = omml.indexOf("<m:oMath");
        int to = omml.lastIndexOf("</m:oMath>");
        if (from < 0 || to < 0) {
            throw new IllegalStateException("XSLT не вернул m:oMath: " + omml);
        }
        String fragment = omml.substring(from, to + "</m:oMath>".length());
        if (!fragment.contains("xmlns:m=")) {
            fragment = fragment.replaceFirst("<m:oMath",
                    "<m:oMath xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\"");
        }
        return fragment;
    }

    /**
     * Полная нагрузка буфера обмена в формате CF_HTML: заголовок с байтовыми
     * смещениями + HTML с `<m:oMath>`. Word вставляет это как уравнение
     * прямо в тело документа.
     */
    public static String buildWordHtmlPayload(String omml) {
        if (!omml.contains("xmlns:m=")) {
            omml = omml.replaceFirst("<m:oMath",
                    "<m:oMath xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\"");
        }
        String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                + "<style>body{font-family:Cambria Math,serif;font-size:14pt}</style></head>"
                + "<body><!--StartFragment-->" + omml + "<!--EndFragment--></body></html>";

        String pre = "Version:0.9\r\n"
                + "StartHTML:0000000000\r\nEndHTML:0000000000\r\n"
                + "StartFragment:0000000000\r\nEndFragment:0000000000\r\n";
        int preLen = pre.getBytes(StandardCharsets.US_ASCII).length;

        byte[] htmlBytes = html.getBytes(StandardCharsets.UTF_8);
        int startHtml = preLen;
        int endHtml = preLen + htmlBytes.length;

        int fragChar = html.indexOf("<!--StartFragment-->") + "<!--StartFragment-->".length();
        int fragByteStart = preLen + html.substring(0, fragChar).getBytes(StandardCharsets.UTF_8).length;
        int endChar = html.indexOf("<!--EndFragment-->");
        int fragByteEnd = preLen + html.substring(0, endChar).getBytes(StandardCharsets.UTF_8).length;

        String header = "Version:0.9\r\n"
                + "StartHTML:" + pad(startHtml) + "\r\nEndHTML:" + pad(endHtml) + "\r\n"
                + "StartFragment:" + pad(fragByteStart) + "\r\nEndFragment:" + pad(fragByteEnd) + "\r\n";
        return header + html;
    }

    private static String pad(int n) {
        return String.format("%010d", n);
    }

    /**
     * Кладёт в буфер обмена уравнение для Word: HTML-вкус с `<m:oMath>` и
     * обычный текст (линейная запись) для остальных приложений.
     */
    public static final java.awt.datatransfer.DataFlavor HTML_FLAVOR;

    static {
        try {
            HTML_FLAVOR = new java.awt.datatransfer.DataFlavor("text/html;class=java.lang.String");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void copyEquationForWord(String mathMl) throws Exception {
        String omml = mathMlToOmml(mathMl);
        String payload = buildWordHtmlPayload(omml);
        String linear = linearFallback(mathMl);

        java.awt.datatransfer.Transferable t = new java.awt.datatransfer.Transferable() {
            @Override
            public java.awt.datatransfer.DataFlavor[] getTransferDataFlavors() {
                return new java.awt.datatransfer.DataFlavor[]{HTML_FLAVOR,
                        java.awt.datatransfer.DataFlavor.stringFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(java.awt.datatransfer.DataFlavor flavor) {
                return flavor.match(HTML_FLAVOR)
                        || flavor.equals(java.awt.datatransfer.DataFlavor.stringFlavor);
            }

            @Override
            public Object getTransferData(java.awt.datatransfer.DataFlavor flavor)
                    throws java.awt.datatransfer.UnsupportedFlavorException {
                if (flavor.match(HTML_FLAVOR)) return payload;
                if (flavor.equals(java.awt.datatransfer.DataFlavor.stringFlavor)) return linear;
                throw new java.awt.datatransfer.UnsupportedFlavorException(flavor);
            }
        };
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(t, null);
    }

    /** Линейная запись формулы (без разметки) для обычного текстового буфера. */
    public static String linearFallback(String mathMl) {
        return mathMl
                .replace("<m:f>", "").replace("</m:f>", "")
                .replace("<m:num>", "").replace("</m:num>", "")
                .replace("<m:den>", "").replace("</m:den>", "")
                .replaceAll("</?m:[a-zA-Z]+[^>]*>", "")
                .replace("&lt;", "<").replace("&gt;", ">")
                .trim();
    }

    /** Сохраняет формулу как HTML-файл с OMML и открывает его в Word. */
    public static File openInWord(String mathMl) throws Exception {
        String omml = mathMlToOmml(mathMl);
        String payload = buildWordHtmlPayload(omml);
        int from = payload.indexOf("<!--StartFragment-->") + "<!--StartFragment-->".length();
        int to = payload.indexOf("<!--EndFragment-->");
        String fragment = payload.substring(from, to);

        File tmp = File.createTempFile("formula-", ".html");
        tmp.deleteOnExit();
        String html = "<html><head><meta charset=\"utf-8\">"
                + "<style>body{font-family:Cambria Math,serif;font-size:14pt}</style></head>"
                + "<body><p>" + fragment + "</p></body></html>";
        Files.writeString(tmp.toPath(), html, StandardCharsets.UTF_8);
        openInWordCom(tmp);
        return tmp;
    }

    /** Открывает файл в Word через COM (PowerShell); при ошибке — системный просмотрщик. */
    static void openInWordCom(File file) throws Exception {
        String path = file.getAbsolutePath().replace("'", "''");
        String script = "$w = New-Object -ComObject Word.Application; "
                + "$w.Visible = $true; "
                + "$d = $w.Documents.Open('" + path + "'); "
                + "if ($d -eq $null) { exit 1 }";
        Process p = new ProcessBuilder("powershell", "-NoProfile",
                "-ExecutionPolicy", "Bypass", "-Command", script).start();
        if (p.waitFor() != 0) {
            Desktop.getDesktop().open(file);
        }
    }
}
