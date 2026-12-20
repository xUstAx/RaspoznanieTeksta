import formulagen.Ast;
import formulagen.FormulaGenerator;
import formulagen.MathMlGen;
import formulagen.WordBridge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Проверка переноса в Word настоящим Word (через COM, отдельный скрипт):
 * каждая формула из списка RoundTripTest.FORMULAS записывается в HTML-файл
 * тем же методом WordBridge.htmlDocument, каким программа открывает формулу
 * в Word (кнопка «Открыть в Word»).
 *
 * Запуск: java WordCheck <каталог>   (нужны target/classes и target/test-classes)
 */
public class WordCheck {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        Files.createDirectories(dir);
        Field f = Class.forName("formulagen.RoundTripTest").getDeclaredField("FORMULAS");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<String> formulas = (List<String>) f.get(null);
        Method mHtml = WordBridge.class.getDeclaredMethod("htmlDocument", String.class);
        mHtml.setAccessible(true);
        StringBuilder sb = new StringBuilder("idx\tfile\tsyntax\tlinear\n");
        for (int i = 0; i < formulas.size(); i++) {
            Ast.Row ast = FormulaGenerator.parse(formulas.get(i));
            String html = (String) mHtml.invoke(null, MathMlGen.toMathMl(ast));
            String name = String.format("formula-%03d.html", i + 1);
            Files.writeString(dir.resolve(name), html, StandardCharsets.UTF_8);
            sb.append(i + 1).append('\t').append(name).append('\t').append(formulas.get(i))
              .append('\t').append(MathMlGen.toLinear(ast)).append('\n');
        }
        Files.writeString(dir.resolve("list.tsv"), sb.toString(), StandardCharsets.UTF_8);
        System.out.println("written " + formulas.size() + " files to " + dir);
    }
}
