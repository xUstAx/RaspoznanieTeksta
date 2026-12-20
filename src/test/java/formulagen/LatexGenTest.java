package formulagen;

import org.junit.jupiter.api.Test;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Проверки генератора LaTeX и того, что его результат действительно рисуется. */
class LatexGenTest {

    private static String latex(String description) {
        return LatexGen.toLatex(Parser.parse(description));
    }

    /** Рисует строку LaTeX в память (без экрана) и считает непустые пиксели. */
    static long ink(String latex) {
        TeXIcon icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_DISPLAY, 30f);
        icon.setForeground(Color.BLACK);
        BufferedImage img = new BufferedImage(icon.getIconWidth() + 4, icon.getIconHeight() + 4,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        icon.paintIcon(null, g, 2, 2);
        g.dispose();
        long n = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF) n++;
            }
        }
        return n;
    }

    @Test
    void конструкции_переводятся_в_latex() {
        assertEquals("\\frac{a}{b}", latex("frac{a}{b}"));
        assertEquals("x^{2}", latex("x^2"));
        assertEquals("x_{1}", latex("x_1"));
        assertEquals("\\sqrt{x}", latex("sqrt{x}"));
        assertEquals("\\sqrt[3]{x}", latex("root{3}{x}"));
        assertEquals("\\left|x\\right|", latex("abs{x}"));
        assertEquals("\\lim_{x \\to 0}", latex("lim_{x to 0}"));
        assertEquals("\\int\\nolimits_{0}^{1}", latex("int_0^1"));
        assertEquals("\\alpha + \\beta", latex("alpha + beta"));
        assertEquals("\\Gamma + \\Delta", latex("Gamma + Delta"));
        assertEquals("\\text{\u03A9}", latex("Omega")); // глиф \Omega в JLatexMath пустой
        assertEquals("\\sin \\left(x\\right)", latex("sin(x)"));
        assertEquals("\\bar{x}", latex("bar{x}"));
        assertEquals("x \\le 1", latex("x le 1"));
    }

    @Test
    void формулы_рисуются() {
        assertTrue(ink(latex("frac{-b pm sqrt{b^2 - 4ac}}{2a}")) > 500);
        assertTrue(ink(latex("int_0^{infty} e^{-x^2} dx = sqrt{pi}/2")) > 500);
        assertTrue(ink(latex("sum_{k=0}^{infty} x^k/k = e^x")) > 500);
        assertTrue(ink(latex("lim_{n to infty} (1 + 1/n)^n = e")) > 500);
    }

    @Test
    void пропуски_шаблонов_рисуются() {
        assertEquals("\\frac{\\,}{\\,}", latex("frac{}{}"));
        assertTrue(ink(latex("frac{}{}")) > 0);
        assertTrue(ink(latex("root{}{}")) > 0);
        assertTrue(ink(latex("int_{}^{}")) > 0);
        assertTrue(ink(latex("sqrt{}")) > 0);
    }

    /** Всё, что умеет выдавать лексер (функции, символы, греческие, большие операции), должно рисоваться. */
    @Test
    void все_имена_лексера_рисуются() {
        List<String> broken = new ArrayList<>();
        for (String f : Lexer.FUNCS.keySet()) {
            checkDraws(f + "(x)", broken);
        }
        for (String s : Lexer.SYMBOLS.keySet()) {
            checkDraws("x " + s + " y", broken);
        }
        for (String g : Lexer.GREEK.keySet()) {
            checkDraws(g, broken);
        }
        for (String op : Lexer.BIGOPS.keySet()) {
            checkDraws(op + "_0^1 x", broken);
        }
        for (String accent : new String[]{"bar", "vec", "hat", "tilde"}) {
            checkDraws(accent + "{x}", broken);
        }
        assertTrue(broken.isEmpty(), "не рисуются: " + broken);
    }

    private static void checkDraws(String description, List<String> broken) {
        try {
            if (ink(latex(description)) == 0) broken.add(description + " (пусто)");
        } catch (RuntimeException e) {
            broken.add(description + " (" + e.getMessage() + ")");
        }
    }

    /** Русские описания тоже должны рисоваться — в том числе сумма без пределов. */
    @Test
    void русские_описания_рисуются() {
        RuEngine ru = new RuEngine();
        ru.setUseNn(false);
        for (String phrase : new String[]{
                "интеграл от нуля до единицы от икс в квадрате",
                "дробь числитель икс плюс один знаменатель икс минус один",
                "корень степени три из икс",
                "икс в квадрате плюс игрек в квадрате равно зет в квадрате",
                "альфа плюс пи",
                "синус от икс",
                "сумма по эн от одного до десяти от эн в квадрате",
                "предел икс при икс стремится к нулю"}) {
            assertTrue(ink(LatexGen.toLatex(ru.parse(phrase))) > 0, "не нарисуется: " + phrase);
        }
    }

    /** Узлы с пустыми или отсутствующими частями не должны давать пустых команд. */
    @Test
    void пустые_узлы_не_ломают_latex() {
        assertEquals("", LatexGen.toLatex(new Ast.Row(List.of(
                new Ast.Ident("", ""), new Ast.Func(""), new Ast.Num("")))));
        assertEquals("x", LatexGen.toLatex(new Ast.Row(List.of(
                new Ast.Script(new Ast.Ident("x", "x"), null, null)))));
        assertEquals("\\sum\\nolimits", LatexGen.toLatex(new Ast.Row(List.of(
                new Ast.BigOp("\u2211", null, null, false)))));
        // не-латинские буквы уходят в \text{…}
        assertEquals("\\text{и} \\text{к} \\text{с} \\text{плюс} 1", LatexGen.toLatex(new Ast.Row(List.of(
                new Ast.Ident("и", "и"), new Ast.Ident("к", "к"),
                new Ast.Ident("с", "с"), new Ast.Ident("плюс", ""), new Ast.Ident("1", "1")))));
    }
}
