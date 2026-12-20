import formulagen.Ast;
import formulagen.DatasetGen;
import formulagen.DatasetGen.Sample;
import formulagen.RuEngine;
import formulagen.RuWords;
import formulagen.SynGen;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Примеры обучающих описаний для пояснительной записки: по одному на шаблон
 * (первый из выборки seed 42 без стечения «минус минус»), разметка ролей и
 * формула, в которую разбирается описание. Без обучения.
 *
 * Запуск: java NnExamples <каталог_результатов>
 */
public class NnExamples {

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of(args[0]);
        Files.createDirectories(outDir);
        PrintStream o = new PrintStream(Files.newOutputStream(outDir.resolve("nn_table.tsv")), true, StandardCharsets.UTF_8);
        List<Sample> train = new DatasetGen(42L).generate(2000);
        RuEngine engine = new RuEngine();
        engine.setUseNn(false);
        String[] kinds = {"frac", "sqrt", "rootN", "integral", "sumProd", "limit", "power"};
        String[] titles = {"дробь", "квадратный корень", "корень степени n", "интеграл", "сумма или произведение",
                "предел", "степень"};
        o.println("template\ttitle\tidx\ttext\ttags\tsyntax");
        int doubleMinus = 0, varNum = 0;
        for (int i = 0; i < train.size(); i++) {
            Sample s = train.get(i);
            if (s.text().contains("минус минус")) doubleMinus++;
            List<RuWords.Tagged> t = s.tagged();
            for (int j = 1; j < t.size(); j++) {
                if (t.get(j - 1).tag() == RuWords.Tag.VAR && t.get(j).tag() == RuWords.Tag.NUM) { varNum++; break; }
            }
        }
        for (int k = 0; k < kinds.length; k++) {
            for (int i = 0; i < train.size(); i++) {
                Sample s = train.get(i);
                if (!kindOf(s).equals(kinds[k]) || s.text().contains("минус минус")) continue;
                Ast.Row ast = engine.parse(s.text());
                StringBuilder tags = new StringBuilder();
                for (RuWords.Tagged t : s.tagged()) {
                    if (!tags.isEmpty()) tags.append(' ');
                    tags.append(t.word()).append(" – ").append(t.tag());
                }
                o.println(kinds[k] + "\t" + titles[k] + "\t" + (i + 1) + "\t" + s.text() + "\t" + tags + "\t"
                        + SynGen.toSyntax(ast));
                break;
            }
        }
        o.close();
        System.out.println("doubleMinus=" + doubleMinus + " varNum=" + varNum + " of " + train.size());
    }

    static String kindOf(Sample s) {
        List<String> w = DatasetGen.tokenize(s.text());
        if (w.get(0).equals("дробь") || w.get(0).equals("отношение") || w.contains("делить")) return "frac";
        if (w.get(0).equals("квадратный") || w.get(0).equals("корень")) {
            boolean degree = w.get(0).equals("корень") && w.size() > 1 && w.get(1).equals("степени");
            return degree ? "rootN" : "sqrt";
        }
        if (w.contains("интеграл")) return "integral";
        if (w.get(0).equals("сумма") || w.get(0).equals("произведение")) return "sumProd";
        if (w.get(0).equals("предел")) return "limit";
        return "power";
    }
}
