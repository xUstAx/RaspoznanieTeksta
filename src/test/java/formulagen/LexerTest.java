package formulagen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// тонкие места лексера: жадное распознавание имён и операторов
class LexerTest {

    private static void checkTokens(String src, Lexer.Kind... expected) {
        var tokens = Lexer.tokenize(src);
        assertEquals(expected.length, tokens.size(),
                "число токенов для «" + src + "»: " + tokens);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], tokens.get(i).kind(),
                    "токен " + i + " для «" + src + "»: " + tokens);
        }
    }

    @Test
    void греческое_имя_распознаётся_жадно() {
        // «pi» + «x», а не «p» + «ix»
        checkTokens("pix", Lexer.Kind.NAME, Lexer.Kind.NAME);
        assertEquals("pi", Lexer.tokenize("pix").get(0).text());
    }

    @Test
    void многосимвольные_операторы() {
        checkTokens("<=", Lexer.Kind.OPER);
        assertEquals("\u2264", Lexer.tokenize("<=").get(0).text());

        checkTokens("a<=b", Lexer.Kind.NAME, Lexer.Kind.OPER, Lexer.Kind.NAME);
        assertEquals("\u2264", Lexer.tokenize("<=").get(0).text());
    }

    @Test
    void минус_типографский_звёздочка_точка() {
        assertEquals("\u2212", Lexer.tokenize("-").get(0).text());
        assertEquals("\u22C5", Lexer.tokenize("*").get(0).text());
    }

    @Test
    void числа_с_точкой() {
        checkTokens("3.14", Lexer.Kind.NUM);
        assertEquals("3.14", Lexer.tokenize("3.14").get(0).text());
    }

    @Test
    void ключевые_слова_конструкций() {
        checkTokens("frac", Lexer.Kind.NAME);
        checkTokens("sqrt", Lexer.Kind.NAME);
        checkTokens("lim", Lexer.Kind.NAME);
        checkTokens("int", Lexer.Kind.NAME);
    }

    @Test
    void факториал_и_штрих_производной_это_знаки() {
        checkTokens("x!", Lexer.Kind.NAME, Lexer.Kind.OPER);
        assertEquals("!", Lexer.tokenize("x!").get(1).text());
        assertEquals("\u2032", Lexer.tokenize("f'(x)").get(1).text(), "штрих производной");
        assertDoesNotThrow(() -> Parser.parse("f'(x) + x'' + n!"), "штрих и факториал разбираются");
        // «не равно» по-прежнему один знак
        checkTokens("a!=b", Lexer.Kind.NAME, Lexer.Kind.OPER, Lexer.Kind.NAME);
        assertEquals("\u2260", Lexer.tokenize("a!=b").get(1).text());
    }

    @Test
    void неизвестный_символ_ошибка() {
        assertThrows(FormulaException.class, () -> Lexer.tokenize("x @ y"));
    }
}
