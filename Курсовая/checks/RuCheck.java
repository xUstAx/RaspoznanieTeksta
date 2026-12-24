import formulagen.Ast;
import formulagen.FormulaGenerator;
import formulagen.LatexGen;
import formulagen.MathMlGen;
import formulagen.RuEngine;
import formulagen.SynGen;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Проверка утверждений раздела «ограничения» и примеров работы на текущем коде
 * (словарный режим, без нейросети).
 *
 * Запуск: java RuCheck <каталог_результатов>
 */
public class RuCheck {
    public static void main(String[] args) throws Exception {
        Path outDir = Path.of(args[0]);
        Files.createDirectories(outDir);
        StringBuilder o = new StringBuilder();
        String[][] ru = {
            {"ограничение", "икс в степени минус два"},
            {"ограничение", "интеграл от минус бесконечности до нуля от икс"},
            {"ограничение", "тангенс от пи делить на четыре равно один"},
            {"пример", "дробь числитель минус бэ ± корень из бэ в квадрате минус 4ac знаменатель 2a"},
            {"пример", "интеграл от нуля до единицы от дробь числитель икс знаменатель корень из икс плюс один"},
            {"пример", "сумма по ка от одного до эн от ка в квадрате равно дробь числитель эн умножить на (эн плюс один) умножить на (два эн плюс один) знаменатель шесть"},
            {"пример", "корень третьей степени из x-b в квадрате, это разделить на x-2"},
            {"пример", "предел синус от икс делить на икс при икс стремится к нулю равно один"},
            {"пример", "матрица (икс в квадрате, один; ноль, экспонента в степени икс)"},
            {"пример", "икс с индексом один плюс икс с индексом два плюс икс с индексом эн равно ноль"},
            {"пример", "икс с вектором плюс игрек с вектором равно норма (икс плюс игрек)"},
            {"пример", "пол от икс плюс потолок от игрек плюс норма вэ с вектором"},
            {"пример", "минимум из икс в квадрате плюс один при икс больше нуля"},
            {"пример", "эн факториал"},
            {"пример", "дробь числитель эн факториал знаменатель ка факториал умножить на (эн минус ка) факториал"},
            {"пример", "икс штрих плюс игрек двойной штрих"},
            {"пример", "производная от (икс плюс игрек) плюс эн факториал"},
            {"пример", "система уравнений (икс плюс игрек равно три; икс минус игрек равно один)"},
            {"пример", "совокупность (икс равно один; игрек равно два)"},
            {"пример", "икс с ударением плюс игрек"},
        };
        for (String[] item : ru) {
            RuEngine e = new RuEngine();
            e.setUseNn(false);
            String res;
            try {
                Ast.Row ast = e.parse(item[1]);
                res = SynGen.toSyntax(ast) + "   |   " + LatexGen.toLatex(ast);
            } catch (RuntimeException ex) {
                res = "ОШИБКА: " + ex.getMessage();
            }
            o.append("ru\t").append(item[0]).append('\t').append(item[1]).append('\t').append(res)
             .append('\t').append("пропущены: ").append(e.skippedWords()).append('\n');
        }
        String[] syntax = {
            "frac{-b pm sqrt{b^2 - 4ac}}{2a}",
            "int_0^{infty} e^{-x^2} dx = sqrt{pi}/2",
            "sum_{k=1}^{n} k = frac{n(n+1)}{2}",
            "lim_{n to infty} (1 + 1/n)^n = e",
            "A pmatrix{a, b; c, d} = norm{x} + floor{frac{1}{2}} + dot{x}",
            "oint_{partial D} x y^2 dy - x^2 y dx = iint_{D} (x^2 + y^2) dx dy",
            "f(x) = frac{1}{sigma sqrt{2 pi}} e^{-frac{(x - mu)^2}{2 sigma^2}}",
            "log_2(x) + max_{x in [a, b]} f(x)",
            "5! + frac{n!}{k!(n - k)!}",
            "f'(x) + f''(x) + x^2'",
            "cases{x + y = 3; x - y = 1}",
            "bcases{frac{a}{b} = 1; sqrt{x} = 2}",
            "x^{} + frac{}{}",
        };
        for (String s : syntax) {
            String res;
            try {
                Ast.Row ast = FormulaGenerator.parse(s);
                res = LatexGen.toLatex(ast) + "   |   линейная: " + MathMlGen.toLinear(ast);
            } catch (RuntimeException ex) {
                res = "ОШИБКА: " + ex.getMessage();
            }
            o.append("syntax\t-\t").append(s).append('\t').append(res).append('\n');
        }
        Files.writeString(outDir.resolve("ru_check.tsv"), o.toString(), StandardCharsets.UTF_8);
        System.out.println("written " + (ru.length + syntax.length) + " rows");
    }
}
