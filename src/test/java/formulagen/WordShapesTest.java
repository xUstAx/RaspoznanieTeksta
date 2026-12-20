package formulagen;

import org.junit.jupiter.api.Test;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Запись для Word: в буфер обмена и в файл идёт MathML (единственное, что Word
 * собирает в родное уравнение), причём в тех видах, из которых получаются его
 * собственные объекты — скобка, функция, крупный оператор с телом, матрица и
 * пустые поля-заглушки.
 */
class WordShapesTest {

    private static String mathMl(String syntax) {
        return MathMlGen.toMathMl(Parser.parse(syntax));
    }

    @Test
    void для_word_идёт_mathml_а_не_внутренняя_разметка() throws Exception {
        String mathMl = mathMl("frac{a}{b}");
        assertTrue(WordBridge.htmlDocument(mathMl).contains(mathMl), "в файле для Word должна быть формула в MathML");
        String html = htmlOnClipboard(mathMl);
        assertTrue(html.contains(mathMl), "в буфере обмена должна быть формула в MathML");
        assertFalse(html.contains("<m:oMath"), "внутреннюю разметку Word из HTML Word не понимает");
    }

    /** HTML из порции буфера обмена — теми же байтами, какие уходят в систему. */
    private static String htmlOnClipboard(String fragment) throws Exception {
        assertEquals(byte[].class, WordBridge.HTML_FLAVOR.getRepresentationClass(),
                "строку Java перед записью в «HTML Format» сериализует — перед документом оказались бы лишние байты");
        Transferable portion = WordBridge.htmlTransferable(WordBridge.page(fragment), "текст");
        assertTrue(portion.isDataFlavorSupported(WordBridge.HTML_FLAVOR));
        assertEquals(portion.getTransferData(DataFlavor.stringFlavor), "текст", "для остальных программ — текст");
        return new String((byte[]) portion.getTransferData(WordBridge.HTML_FLAVOR), StandardCharsets.UTF_8);
    }

    @Test
    void в_буфере_обмена_между_маркерами_лежит_ровно_формула() throws Exception {
        String mathMl = mathMl("frac{α + 1}{β} cdot sum_{i=1}^{n} i");
        String html = htmlOnClipboard(mathMl);
        int from = html.indexOf("<!--StartFragment-->") + "<!--StartFragment-->".length();
        int to = html.indexOf("<!--EndFragment-->");
        assertTrue(from > 0 && to > from, "нужны маркеры начала и конца фрагмента");
        assertEquals(mathMl, html.substring(from, to), "между маркерами — только формула");
        assertTrue(html.contains("<meta charset=\"utf-8\">"), "кодировка объявлена в документе: байты идут в UTF-8");
    }

    @Test
    void скобка_функция_и_тело_оператора_записаны_как_их_собирает_word() {
        assertTrue(mathMl("(x+1)^2").contains("<msup><mfenced open=\"(\" close=\")\">"));
        assertTrue(mathMl("sin(x)").contains("\u2061"), "функция: имя + знак применения + аргумент");
        assertTrue(mathMl("log_2(x)").contains("<msub><mi mathvariant=\"normal\">log</mi>"));
        assertTrue(mathMl("max_{x} f(x)").contains("<munder><mo>max</mo>"));
        assertTrue(mathMl("lim_{x to 0} x").contains("<munder><mo>lim</mo>"));
        assertTrue(mathMl("int_0^1 x dx").contains("</msubsup><mrow><mi>x</mi>"), "тело интеграла — одна строка");
        assertTrue(mathMl("norm{x}").contains("open=\"\u2016\" close=\"\u2016\""));
        assertTrue(mathMl("floor{x}").contains("open=\"\u230A\" close=\"\u230B\""));
        assertTrue(mathMl("dot{x}").contains("<mover accent=\"true\"><mi>x</mi><mo>\u02D9</mo>"));
        assertTrue(mathMl("breve{a}").contains("<mo>\u02D8</mo>"));
    }

    @Test
    void пустые_поля_записаны_пустыми_строками() {
        assertTrue(mathMl("frac{}{}").contains("<mfrac><mrow/><mrow/></mfrac>"));
        assertTrue(mathMl("sqrt{}").contains("<msqrt><mrow/></msqrt>"));
        assertTrue(mathMl("vec{}").contains("<mover accent=\"true\"><mrow/>"));
        assertTrue(mathMl("pmatrix{, ; , }").contains("<mtd><mrow/></mtd>"));
        assertTrue(mathMl("()_{i}").contains("<msub><mfenced open=\"(\" close=\")\"><mrow/></mfenced>"));
    }

    @Test
    void матрица_записана_таблицей_в_своих_скобках() {
        String ml = mathMl("vmatrix{a, b; c, d}");
        assertTrue(ml.contains("<mfenced open=\"|\" close=\"|\"><mtable>"));
        assertTrue(ml.contains("<mtr><mtd><mi>a</mi></mtd><mtd><mi>b</mi></mtd></mtr>"
                + "<mtr><mtd><mi>c</mi></mtd><mtd><mi>d</mi></mtd></mtr></mtable>"));
        assertTrue(mathMl("bmatrix{x; y}").contains("<mfenced open=\"[\" close=\"]\"><mtable>"));
        assertFalse(mathMl("matrix{x}").contains("<mfenced"), "без скобок — просто таблица");
    }

    @Test
    void офисный_конвертер_показывает_ту_же_структуру() {
        if (WordBridge.findMml2OmmlXsl() == null) return; // Office не установлен — проверить нечем
        List<String> broken = new ArrayList<>();
        String[][] cases = {
                {"frac{}{}", "<m:f><m:fPr><m:type m:val=\"bar\"/></m:fPr><m:num/><m:den/></m:f>"},
                {"sin(x)", "<m:func><m:fName>"},
                {"lim_{x to 0} x", "<m:limLow>"},
                {"pmatrix{a, b; c, d}", "<m:d><m:dPr><m:sepChr m:val=\",\"/></m:dPr><m:e><m:m>"},
                {"vec{}", "<m:acc><m:accPr><m:chr m:val=\"\u20D7\"/></m:accPr><m:e/></m:acc>"},
                {"int_0^1 x dx", "<m:nary><m:naryPr><m:chr m:val=\"\u222B\"/>"}};
        for (String[] c : cases) {
            try {
                String omml = WordBridge.mathMlToOmml(mathMl(c[0]));
                // свойства (шрифты и прочее) у конвертера зависят от версии Office — убираю
                String plain = omml.replaceAll("<m:ctrlPr>.*?</m:ctrlPr>", "").replaceAll("\\s+", "");
                if (!plain.contains(c[1].replaceAll("\\s+", ""))) broken.add(c[0] + " → " + plain);
            } catch (Exception e) {
                broken.add(c[0] + ": " + e);
            }
        }
        assertEquals(List.of(), broken);
    }
}
