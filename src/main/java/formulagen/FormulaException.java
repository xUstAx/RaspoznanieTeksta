package formulagen;

/** Ошибка в текстовом описании формулы (синтаксис, незакрытые скобки и т.п.). */
public class FormulaException extends RuntimeException {

    public FormulaException(String message) {
        super(message);
    }
}
