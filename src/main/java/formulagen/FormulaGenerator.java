package formulagen;

// публичный фасад генератора: текстовое описание → разбор → MathML → Word
public final class FormulaGenerator {

    // описание в компактном синтаксисе → AST формулы. бросает FormulaException
    public static Ast.Row parse(String description) {
        return Parser.parse(description);
    }

    // описание формулы → документ MathML. бросает FormulaException
    public static String generateMathMl(String description) {
        return MathMlGen.fromDescription(description);
    }

    // описание формулы → линейная запись (для текстового буфера обмена)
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

    // файл офисного конвертера MathML → OMML; null, если Office не найден
    public static java.nio.file.Path wordConverterPath() {
        return WordBridge.findMml2OmmlXsl();
    }

    private FormulaGenerator() {}
}
