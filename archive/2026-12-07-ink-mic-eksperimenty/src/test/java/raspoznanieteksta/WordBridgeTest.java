package raspoznanieteksta;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Мост в Word: MathML → OMML (офисный XSLT) → CF_HTML для буфера. */
class WordBridgeTest {

    @Test
    void officeXslFoundOnThisMachine() {
        // на машинах без Office тест пропускается
        Path xsl = WordBridge.findMml2OmmlXsl();
        assumeTrue(xsl != null, "Office не установлен — конвертер недоступен");
        assertTrue(Files.isRegularFile(xsl));
    }

    @Test
    void mathMlToOmmlProducesMathMarkup() throws Exception {
        assumeTrue(WordBridge.findMml2OmmlXsl() != null, "Office не установлен");
        // MathML корня из дроби 1/x — как из нашего конвейера
        String mathMl = "<math xmlns=\"http://www.w3.org/1998/Math/MathML\">"
                + "<msqrt><mrow><mfrac><mrow><mn>1</mn></mrow><mrow><mi>x</mi></mrow>"
                + "</mfrac></mrow></msqrt></math>";
        String omml = WordBridge.mathMlToOmml(mathMl);
        assertTrue(omml.contains("<m:oMath"), "OMML содержит oMath");
        assertTrue(omml.contains("xmlns:m="), "объявлено пространство имён Office Math");
        // дробь и радикал в терминах OMML: m:f и m:rad
        assertTrue(omml.contains("<m:f>") || omml.contains("<m:f "), "дробь m:f: " + omml);
        assertTrue(omml.contains("<m:rad>") || omml.contains("<m:rad "), "радикал m:rad: " + omml);
    }

    @Test
    void cfHtmlPayloadIsWellFormed() throws Exception {
        assumeTrue(WordBridge.findMml2OmmlXsl() != null, "Office не установлен");
        String mathMl = "<math xmlns=\"http://www.w3.org/1998/Math/MathML\">"
                + "<mfrac><mn>1</mn><mi>x</mi></mfrac></math>";
        String payload = WordBridge.buildWordHtmlPayload(
                WordBridge.mathMlToOmml(mathMl));

        assertTrue(payload.startsWith("Version:0.9\r\n"), "CF_HTML начинается с версии");
        assertTrue(payload.contains("StartHTML:"), "есть StartHTML");

        int startHtml = Integer.parseInt(payload.replaceAll(
                "(?s).*StartHTML:(\\d{10}).*", "$1"));
        int endHtml = Integer.parseInt(payload.replaceAll(
                "(?s).*EndHTML:(\\d{10}).*", "$1"));
        int startFrag = Integer.parseInt(payload.replaceAll(
                "(?s).*StartFragment:(\\d{10}).*", "$1"));
        int endFrag = Integer.parseInt(payload.replaceAll(
                "(?s).*EndFragment:(\\d{10}).*", "$1"));
        assertTrue(0 < startFrag && startFrag < endFrag && endFrag <= endHtml
                        && startHtml < startFrag,
                "смещения фрагмента согласованы");
        assertTrue(endHtml <= payload.getBytes("UTF-8").length, "EndHTML не за пределами");

        String fragment = payload.substring(startFrag, endFrag);
        assertTrue(fragment.contains("<m:oMath"), "фрагмент содержит oMath");
        assertFalse(fragment.contains("<!--StartFragment-->"), "маркеры вне фрагмента");
    }

}
