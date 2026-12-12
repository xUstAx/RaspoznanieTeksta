package formulagen;

/**
 * Публичный фасад генератора: текстовое описание → разбор → MathML → Word.
 */
public final class FormulaGenerator {

    /** Описание в компактном синтаксисе → AST формулы. Бросает FormulaException. */
    public static Ast.Row parse(String description) {
        return Parser.parse(description);
    }

    /** Описание формулы → документ MathML. Бросает FormulaException. */
    public static String generateMathMl(String description) {
        return MathMlGen.fromDescription(description);
    }

    /** Описание формулы → линейная запись (для текстового буфера обмена). */
    public static String generateLinear(String description) {
        return MathMlGen.toLinear(Parser.parse(description));
    }

    /**
     * Кладёт формулу в буфер обмена в формате Word (вставка по Ctrl+V).
     * @return линейная запись формулы (для показа пользователю).
     */
    public static String copyToClipboardForWord(String description) throws Exception {
        String mathMl = generateMathMl(description);
        String linear = generateLinear(description);
        WordBridge.copyEquationForWord(mathMl, linear);
        return linear;
    }

    /** Открывает формулу в новом документе Word. @return созданный файл. */
    public static java.io.File openInWord(String description) throws Exception {
        return WordBridge.openInWord(generateMathMl(description));
    }

    /** Файл офисного конвертера MathML → OMML; null, если Office не найден. */
    public static java.nio.file.Path wordConverterPath() {
        return WordBridge.findMml2OmmlXsl();
    }

    private FormulaGenerator() {}
}
