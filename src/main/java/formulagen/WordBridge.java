package formulagen;

import java.awt.Desktop;
import java.awt.Toolkit;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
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
 * Мост в Word: буфер обмена и файл для Word.
 *
 * Оба получают формулу в записи MathML внутри HTML — Word сам превращает её
 * в родное уравнение из своих объектов (дробь, корень, крупный оператор,
 * скобка, функция, матрица), причём пустые поля блоков становятся пустыми
 * полями-заглушками. Внутреннюю разметку Word (OMML) из HTML он не понимает —
 * проверено настоящим Word: оставался только текст формулы.
 *
 * {@link #mathMlToOmml} — перевод MathML во внутреннюю разметку Word через
 * офисный конвертер MML2OMML.XSL; программе для вставки он не нужен, служит
 * чтобы посмотреть внутреннюю запись формулы (и в автоматических проверках).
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
     * Внутренняя разметка формулы Word (OMML) из MathML — через офисный XSLT.
     * Возвращает фрагмент `<m:oMath>…</m:oMath>` с объявленным пространством
     * имён Office Math.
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
        if (from < 0) {
            throw new IllegalStateException("XSLT не вернул m:oMath: " + omml);
        }
        int to = omml.lastIndexOf("</m:oMath>");
        String fragment;
        if (to >= from) {
            fragment = omml.substring(from, to + "</m:oMath>".length());
        } else {
            // пустая формула даёт одиночный тег <m:oMath/>
            int selfClose = omml.indexOf("/>", from);
            if (selfClose < 0 || omml.indexOf('>', from) != selfClose + 1) {
                throw new IllegalStateException("XSLT не вернул закрывающий тег m:oMath: " + omml);
            }
            fragment = omml.substring(from, selfClose) + ">";
        }
        if (!fragment.contains("xmlns:m=")) {
            fragment = fragment.replaceFirst("<m:oMath",
                    "<m:oMath xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\"");
        }
        return fragment;
    }

    /** HTML-страница с фрагментом, отмеченным маркерами начала и конца. */
    static String page(String fragment) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                + "<style>body{font-family:Cambria Math,serif;font-size:14pt}</style></head>"
                + "<body><!--StartFragment-->" + fragment + "<!--EndFragment--></body></html>";
    }

    /** Кладёт HTML-фрагмент в буфер обмена (вкус text/html) вместе с его текстовой записью для остальных приложений. */
    public static void copyHtml(String fragment, String plainText) {
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(htmlTransferable(page(fragment), plainText), null);
    }

    /** Порция буфера обмена: HTML-страница с фрагментом — для Word, текстовая запись — для остальных программ. */
    static java.awt.datatransfer.Transferable htmlTransferable(String html, String plainText) {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        return new java.awt.datatransfer.Transferable() {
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
                if (flavor.match(HTML_FLAVOR)) return bytes;
                if (flavor.equals(java.awt.datatransfer.DataFlavor.stringFlavor)) return plainText;
                throw new java.awt.datatransfer.UnsupportedFlavorException(flavor);
            }
        };
    }

    /**
     * Вкус буфера обмена с HTML в кодировке UTF-8 (она же объявлена в самом
     * документе). Данные — байты: записывая их в системный формат «HTML Format»,
     * Java добавляет свой заголовок с байтовыми смещениями, как программы Office.
     * Строку она перед этим сериализует — и перед документом оказались бы
     * лишние байты (проверено на настоящем буфере).
     */
    public static final java.awt.datatransfer.DataFlavor HTML_FLAVOR =
            new java.awt.datatransfer.DataFlavor("text/html;class=\"[B\";charset=utf-8", "HTML");

    /**
     * Кладёт в буфер обмена уравнение для Word: HTML с формулой в записи
     * MathML (Word собирает из неё родное уравнение) и обычный текст — его
     * линейная запись — для остальных приложений.
     * После этого в Word достаточно нажать Ctrl+V.
     */
    public static void copyEquationForWord(String mathMl, String linearText) {
        copyHtml(mathMl, linearText);
    }

    /** HTML-документ с формулой в записи MathML — Word открывает его документом с родным уравнением. */
    static String htmlDocument(String mathMl) {
        return page("<p>" + mathMl + "</p>");
    }

    /** Сохраняет формулу как HTML-файл и открывает его в Word. */
    public static File openInWord(String mathMl) throws Exception {
        File tmp = File.createTempFile("formula-", ".html");
        tmp.deleteOnExit();
        Files.writeString(tmp.toPath(), htmlDocument(mathMl), StandardCharsets.UTF_8);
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
