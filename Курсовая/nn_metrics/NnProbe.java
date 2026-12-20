import formulagen.Ast;
import formulagen.DatasetGen;
import formulagen.DatasetGen.Sample;
import formulagen.LatexGen;
import formulagen.MathMlGen;
import formulagen.RuEngine;
import formulagen.RuGen;
import formulagen.RuWords;
import formulagen.SynGen;
import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.dataset.DataSet;
import org.nd4j.linalg.factory.Nd4j;

import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Замер настоящего обучения LSTM-разметчика (та же конфигурация и тот же порядок
 * вызовов fit, что в NnTagger.train) с метриками по эпохам, примерами обучающих
 * описаний и проверкой на естественных описаниях. Код проекта не меняется:
 * доступ к закрытым методам — через reflection.
 *
 * Запуск: java -Xmx3g NnProbe <каталог_результатов>
 */
public class NnProbe {

    static final int EPOCHS = 15;
    static final int TRAIN_N = 2000;
    static final int HOLDOUT_N = 1500;
    static final long TRAIN_SEED = 42L;
    static final long HOLDOUT_SEED = 20261220L;

    static Constructor<?> ctor;
    static Method mConf, mToDs, mTag, mTrain;
    static Field fNet;
    static Map<String, Integer> vocab;
    static RuWords.Tag[] TAGS = RuWords.Tag.values();

    public static void main(String[] args) throws Exception {
        long tAll = System.currentTimeMillis();
        Path outDir = Path.of(args[0]);
        Files.createDirectories(outDir);
        PrintStream o = utf8(outDir.resolve("nn_report.txt"));

        Class<?> c = Class.forName("formulagen.NnTagger");
        ctor = c.getDeclaredConstructor();
        ctor.setAccessible(true);
        mConf = c.getDeclaredMethod("conf");
        mConf.setAccessible(true);
        mToDs = c.getDeclaredMethod("toDataSet", List.class, List.class);
        mToDs.setAccessible(true);
        mTag = c.getDeclaredMethod("tag", List.class);
        mTag.setAccessible(true);
        mTrain = c.getDeclaredMethod("train", List.class, int.class);
        mTrain.setAccessible(true);
        fNet = c.getDeclaredField("net");
        fNet.setAccessible(true);
        Field fVocab = c.getDeclaredField("vocab");
        fVocab.setAccessible(true);

        Object tagger = ctor.newInstance();
        vocab = (Map<String, Integer>) fVocab.get(tagger);
        o.println("== СЛОВАРЬ И РОЛИ ==");
        o.println("vocabSize (включая <unk>) = " + vocab.size());
        o.println("RuWords.DICT.size = " + RuWords.DICT.size());
        StringBuilder tagsLine = new StringBuilder();
        for (RuWords.Tag t : TAGS) tagsLine.append(t).append(' ');
        o.println("tags = " + TAGS.length + ": " + tagsLine.toString().trim());

        // --- данные ---
        DatasetGen gen = new DatasetGen(TRAIN_SEED);
        List<Sample> train = gen.generate(TRAIN_N);
        List<Sample> holdout = new DatasetGen(HOLDOUT_SEED).generate(HOLDOUT_N);

        o.println();
        o.println("== ВЫБОРКИ ==");
        stats(o, "train   ", train);
        stats(o, "holdout ", holdout);
        Set<String> trainWords = new HashSet<>();
        for (Sample s : train) trainWords.addAll(DatasetGen.tokenize(s.text()));
        o.println("различных слов в train = " + trainWords.size());

        long totalWords = 0;
        long[] tagCount = new long[TAGS.length];
        for (Sample s : train) {
            for (RuWords.Tagged t : s.tagged()) {
                tagCount[t.tag().ordinal()]++;
                totalWords++;
            }
        }
        StringBuilder tsv = new StringBuilder("tag\tcount\tshare\tmeaning\n");
        o.println("распределение ролей в train (слов):");
        for (int i = 0; i < TAGS.length; i++) {
            double share = 100.0 * tagCount[i] / totalWords;
            o.println(String.format(Locale.ROOT, "  %-6s %6d  %5.2f%%", TAGS[i], tagCount[i], share));
            tsv.append(TAGS[i]).append('\t').append(tagCount[i]).append('\t')
               .append(String.format(Locale.ROOT, "%.4f", share)).append('\t').append(meaning(TAGS[i])).append('\n');
        }
        Files.writeString(outDir.resolve("nn_class_counts.tsv"), tsv.toString(), StandardCharsets.UTF_8);

        // --- проверка того, что повторённый цикл совпадает с NnTagger.train ---
        o.println();
        o.println("== ПРОВЕРКА ПОВТОРЁННОГО ЦИКЛА (маленький прогон) ==");
        List<Sample> small = new DatasetGen(7L).generate(300);
        Object real = ctor.newInstance();
        double realLoss = (Double) mTrain.invoke(real, small, 2);
        MultiLayerNetwork realNet = (MultiLayerNetwork) fNet.get(real);
        MultiLayerNetwork repNet = new MultiLayerNetwork((MultiLayerConfiguration) mConf.invoke(tagger));
        repNet.init();
        for (int e = 0; e < 2; e++) {
            for (Sample s : small) repNet.fit((DataSet) mToDs.invoke(tagger, DatasetGen.tokenize(s.text()), s.tagged()));
        }
        INDArray diff = realNet.params().sub(repNet.params());
        double maxDiff = 0;
        for (long i = 0; i < diff.length(); i++) maxDiff = Math.max(maxDiff, Math.abs(diff.getDouble(i)));
        o.println("максимальная разница весов NnTagger.train и повторённого цикла (300 описаний x 2 эпохи): " + maxDiff);
        o.println("score() последнего примера (то, что возвращает NnTagger.train): " + realLoss);

        // --- обучение ---
        o.println();
        o.println("== ОБУЧЕНИЕ: " + TRAIN_N + " описаний x " + EPOCHS + " эпох, seed данных " + TRAIN_SEED
                + ", seed сети 42 ==");
        MultiLayerNetwork net = new MultiLayerNetwork((MultiLayerConfiguration) mConf.invoke(tagger));
        net.init();
        MultiLayerNetwork evalNet = new MultiLayerNetwork((MultiLayerConfiguration) mConf.invoke(tagger));
        evalNet.init();
        o.println(net.summary());
        o.println("paramLayer0=" + net.getLayer(0).numParams() + " paramLayer1=" + net.getLayer(1).numParams()
                + " total=" + net.numParams());

        StringBuilder m = new StringBuilder("epoch\ttrain_loss\ttrain_word_acc\ttrain_sent_acc\t"
                + "holdout_loss\tholdout_word_acc\tholdout_sent_acc\tfit_seconds\tlast_score\n");
        int[][] confusion = new int[TAGS.length][TAGS.length];
        double fitTotal = 0;
        for (int e = 1; e <= EPOCHS; e++) {
            long t0 = System.nanoTime();
            for (Sample s : train) {
                net.fit((DataSet) mToDs.invoke(tagger, DatasetGen.tokenize(s.text()), s.tagged()));
            }
            double fitSec = (System.nanoTime() - t0) / 1e9;
            fitTotal += fitSec;
            double lastScore = net.score();
            double[] tr = eval(evalNet, net, train, null);
            double[] ho = eval(evalNet, net, holdout, e == EPOCHS ? confusion : null);
            o.println(String.format(Locale.ROOT,
                    "эпоха %2d: train loss %.4f word %.4f sent %.4f | holdout loss %.4f word %.4f sent %.4f"
                            + " | fit %.1f s | score() %.4f",
                    e, tr[0], tr[1], tr[2], ho[0], ho[1], ho[2], fitSec, lastScore));
            m.append(e).append('\t').append(fmt(tr[0])).append('\t').append(fmt(tr[1])).append('\t').append(fmt(tr[2]))
             .append('\t').append(fmt(ho[0])).append('\t').append(fmt(ho[1])).append('\t').append(fmt(ho[2]))
             .append('\t').append(String.format(Locale.ROOT, "%.2f", fitSec)).append('\t')
             .append(fmt(lastScore)).append('\n');
        }
        Files.writeString(outDir.resolve("nn_metrics.tsv"), m.toString(), StandardCharsets.UTF_8);
        o.println("суммарное время fit: " + String.format(Locale.ROOT, "%.1f", fitTotal) + " с ("
                + String.format(Locale.ROOT, "%.1f", fitTotal / 60) + " мин)");

        o.println();
        o.println("== МАТРИЦА ОШИБОК НА КОНТРОЛЬНОЙ ВЫБОРКЕ (последняя эпоха), верная роль -> предсказанная ==");
        long wrong = 0, diag = 0, all = 0;
        for (int g = 0; g < TAGS.length; g++) {
            for (int p = 0; p < TAGS.length; p++) {
                all += confusion[g][p];
                if (g == p) diag += confusion[g][p];
                else if (confusion[g][p] > 0) {
                    o.println("  " + TAGS[g] + " -> " + TAGS[p] + ": " + confusion[g][p]);
                    wrong += confusion[g][p];
                }
            }
        }
        o.println("слов в контрольной выборке: " + all + ", верно: " + diag + ", ошибок: " + wrong);
        StringBuilder pr = new StringBuilder("tag\tholdout_total\tholdout_correct\trecall\n");
        for (int g = 0; g < TAGS.length; g++) {
            long tot = 0;
            for (int p = 0; p < TAGS.length; p++) tot += confusion[g][p];
            double rec = tot == 0 ? 0 : (double) confusion[g][g] / tot;
            o.println(String.format(Locale.ROOT, "  %-6s всего %6d верно %6d полнота %.4f", TAGS[g], tot, confusion[g][g], rec));
            pr.append(TAGS[g]).append('\t').append(tot).append('\t').append(confusion[g][g]).append('\t')
              .append(fmt(rec)).append('\n');
        }
        Files.writeString(outDir.resolve("nn_recall.tsv"), pr.toString(), StandardCharsets.UTF_8);

        // --- примеры обучающих описаний ---
        RuEngine dictEngine = newEngine(false);
        o.println();
        o.println("== ПРИМЕРЫ ОБУЧАЮЩИХ ОПИСАНИЙ (первые 14 из train, seed " + TRAIN_SEED + ") ==");
        StringBuilder ex = new StringBuilder("idx\ttext\ttags\tsyntax\tlatex\tlinear\n");
        for (int i = 0; i < 14; i++) {
            Sample s = train.get(i);
            Ast.Row r = dictEngine.parse(s.text());
            String syn = SynGen.toSyntax(r);
            String tex = LatexGen.toLatex(r);
            String lin = MathMlGen.toLinear(r);
            o.println((i + 1) + ". " + s.text());
            o.println("   роли: " + tagString(s.tagged()));
            o.println("   синтаксис: " + syn + "   | LaTeX: " + tex);
            ex.append(i + 1).append('\t').append(s.text()).append('\t').append(tagString(s.tagged()))
              .append('\t').append(syn).append('\t').append(tex).append('\t').append(lin).append('\n');
        }
        Files.writeString(outDir.resolve("nn_examples.tsv"), ex.toString(), StandardCharsets.UTF_8);

        o.println();
        o.println("== ПРИМЕР ПО КАЖДОМУ ШАБЛОНУ (первые подходящие из тех же 2000) ==");
        String[] kinds = {"frac", "sqrt", "rootN", "integral", "sumProd", "limit", "power"};
        Map<String, Sample> firstOf = new java.util.LinkedHashMap<>();
        int[] kindCount = new int[kinds.length];
        for (Sample s : train) {
            String k = kindOf(s);
            for (int i = 0; i < kinds.length; i++) if (kinds[i].equals(k)) kindCount[i]++;
            firstOf.putIfAbsent(k, s);
        }
        StringBuilder kt = new StringBuilder("template\tcount\texample\tsyntax\n");
        for (int i = 0; i < kinds.length; i++) {
            Sample s = firstOf.get(kinds[i]);
            String syn = s == null ? "" : SynGen.toSyntax(dictEngine.parse(s.text()));
            o.println(kinds[i] + " (" + kindCount[i] + "): " + (s == null ? "-" : s.text()) + "   =>   " + syn);
            kt.append(kinds[i]).append('\t').append(kindCount[i]).append('\t')
              .append(s == null ? "" : s.text()).append('\t').append(syn).append('\n');
        }
        Files.writeString(outDir.resolve("nn_templates.tsv"), kt.toString(), StandardCharsets.UTF_8);

        // --- обученная сеть в теггер; естественные описания ---
        fNet.set(tagger, net);
        String[] natural = {
            "икс в квадрате плюс игрек в квадрате равно зет в квадрате",
            "дробь числитель один знаменатель два пи",
            "корень из (икс плюс игрек) в квадрате",
            "экспонента в степени икс плюс синус от икс",
            "модуль (икс минус три) ≤ пять",
            "икс с индексом один плюс икс с индексом два плюс икс с индексом эн равно ноль",
            "дробь числитель минус бэ ± корень из бэ в квадрате минус 4ac знаменатель 2a",
            "предел синус от икс делить на икс при икс стремится к нулю равно один",
            "интеграл от нуля до единицы от дробь числитель икс знаменатель корень из икс плюс один",
            "интеграл от нуля до пи от синус от тэ дэ тэ равно два",
            "интеграл от нуля до бесконечности от икс в квадрате дэ икс",
            "сумма по эн от одного до бесконечности от дробь числитель один знаменатель эн в квадрате",
            "сумма по ка от одного до эн от ка в квадрате равно дробь числитель эн умножить на (эн плюс один) умножить на (два эн плюс один) знаменатель шесть",
            "произведение по ка от одного до эн от дробь числитель ка знаменатель ка плюс один",
            "дробь числитель икс в кубе знаменатель три, это минус икс в квадрате плюс два",
            "дробь числитель икс минус один в квадрате знаменатель икс плюс один в кубе, это умножить на пи",
            "косинус от тэ в квадрате плюс синус от тэ в квадрате равно один",
            "матрица (икс в квадрате, один; ноль, экспонента в степени икс)",
            "определитель (один, два, три; четыре, пять, шесть; семь, восемь, девять)",
            "A умножить на матрица (а, бэ; це, дэ) равно матрица (икс; игрек)",
            "икс с вектором плюс игрек с вектором равно норма (икс плюс игрек)",
            "икс с чертой плюс игрек с шляпкой плюс зет с точкой",
            "пол от икс плюс потолок от игрек плюс норма вэ с вектором",
            "минимум из икс в квадрате плюс один при икс больше нуля",
            "тройной интеграл от икс дэ икс"
        };
        Method mSplit = RuEngine.class.getDeclaredMethod("splitLatin", List.class);
        mSplit.setAccessible(true);
        Method mAssemble = Class.forName("formulagen.Assembler").getDeclaredMethod("assemble", List.class);
        mAssemble.setAccessible(true);
        Method mTagDict = Class.forName("formulagen.DictTagger").getDeclaredMethod("tag", List.class);
        mTagDict.setAccessible(true);
        Field fDict = RuEngine.class.getDeclaredField("dict");
        fDict.setAccessible(true);

        o.println();
        o.println("== ЕСТЕСТВЕННЫЕ ОПИСАНИЯ: СЕТЬ БЕЗ СЛОВАРЯ ПРОТИВ СЛОВАРЯ ==");
        StringBuilder nat = new StringBuilder("idx\ttext\tnn_tags\tdict_tags\tnn_syntax\tdict_syntax\tsame\tagree\twords\n");
        int sameFormula = 0, sameWords = 0, totalWordsN = 0, errCount = 0;
        for (int i = 0; i < natural.length; i++) {
            String text = natural[i];
            List<String> words = (List<String>) mSplit.invoke(null, DatasetGen.tokenize(text));
            RuEngine de = newEngine(false);
            Ast.Row dictAst = de.parse(text);
            String dictSyn = SynGen.toSyntax(dictAst);
            List<RuWords.Tagged> dictTags = (List<RuWords.Tagged>) mTagDict.invoke(fDict.get(de), words);
            List<RuWords.Tagged> nnTags = (List<RuWords.Tagged>) mTag.invoke(tagger, words);
            String nnSyn;
            try {
                Ast.Row nnAst = (Ast.Row) mAssemble.invoke(null, nnTags);
                nnSyn = SynGen.toSyntax(nnAst);
            } catch (Exception ex2) {
                nnSyn = "ОШИБКА: " + rootMessage(ex2);
                errCount++;
            }
            boolean same = nnSyn.equals(dictSyn);
            if (same) sameFormula++;
            int agree = 0;
            for (int k = 0; k < words.size(); k++) {
                totalWordsN++;
                if (nnTags.get(k).tag() == dictTags.get(k).tag()) agree++;
            }
            sameWords += agree;
            o.println((i + 1) + ". " + text);
            o.println("   сеть:    " + tagProbString(evalNet, net, words, nnTags));
            o.println("   словарь: " + tagString(dictTags));
            o.println("   формула сети:    " + nnSyn);
            o.println("   формула словаря: " + dictSyn + (same ? "" : "   <-- РАЗЛИЧАЕТСЯ") + "   [" + agree + "/" + words.size() + "]");
            nat.append(i + 1).append('\t').append(text).append('\t').append(tagString(nnTags)).append('\t')
               .append(tagString(dictTags)).append('\t').append(nnSyn).append('\t').append(dictSyn).append('\t')
               .append(same ? "1" : "0").append('\t').append(agree).append('\t').append(words.size()).append('\n');
        }
        String summary = String.format(Locale.ROOT,
                "естественные описания: формулы совпали %d из %d; роли слов совпали %d из %d (%.1f%%); ошибок сборки %d",
                sameFormula, natural.length, sameWords, totalWordsN, 100.0 * sameWords / totalWordsN, errCount);
        o.println(summary);
        Files.writeString(outDir.resolve("nn_natural.tsv"), nat.toString() + "SUMMARY\t" + summary + "\n", StandardCharsets.UTF_8);

        o.println();
        o.println("== НЕЗНАКОМЫЕ СЛОВА (в обучении их нет: все видны сети как <unk>) ==");
        String[] unknown = {
            "найди корень из икс",
            "пожалуйста вычисли интеграл от нуля до единицы от икс",
            "икс равен игрек",
            "корень из гамма плюс дельта в квадрате",
            "вычисли интеграл от нуля до единицы от икс"
        };
        Method mKnown = Class.forName("formulagen.DictTagger").getDeclaredMethod("known", String.class);
        mKnown.setAccessible(true);
        for (String text : unknown) {
            List<String> words = (List<String>) mSplit.invoke(null, DatasetGen.tokenize(text));
            List<RuWords.Tagged> nnTags = (List<RuWords.Tagged>) mTag.invoke(tagger, words);
            RuEngine de = newEngine(false);
            String dictRes;
            try {
                dictRes = SynGen.toSyntax(de.parse(text));
            } catch (Exception ex2) {
                dictRes = "ОШИБКА: " + rootMessage(ex2);
            }
            StringBuilder unkList = new StringBuilder();
            for (String w : words) if (!((Boolean) mKnown.invoke(null, w))) unkList.append(w).append(' ');
            o.println(text);
            o.println("   незнакомые для словаря: [" + unkList.toString().trim() + "]");
            o.println("   сеть: " + tagProbString(evalNet, net, words, nnTags));
            o.println("   словарь (незнакомые пропущены " + de.skippedWords() + "): " + dictRes);
        }

        o.println();
        o.println("общее время: " + (System.currentTimeMillis() - tAll) / 1000 + " с");
        o.close();
        System.exit(0);
    }

    static String meaning(RuWords.Tag t) {
        return switch (t) {
            case O -> "служебное слово, маркер конструкции";
            case FRAC -> "дробь";
            case SQRT -> "квадратный корень";
            case ROOT -> "корень n-й степени";
            case INT -> "интеграл";
            case SUM -> "сумма";
            case PROD -> "произведение";
            case LIM -> "предел";
            case POW -> "степень";
            case NUM -> "число";
            case VAR -> "переменная";
            case FUNC -> "функция";
            case ADD -> "плюс";
            case SUB -> "минус";
            case MUL -> "умножить";
            case DIV -> "деление";
            case EQ -> "равно";
            case FROM -> "нижний предел (от)";
            case TO -> "верхний предел (до)";
        };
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

    static String rootMessage(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        return t.getMessage();
    }

    static RuEngine newEngine(boolean useNn) {
        RuEngine e = new RuEngine();
        e.setUseNn(useNn);
        return e;
    }

    static String tagString(List<RuWords.Tagged> tags) {
        StringBuilder sb = new StringBuilder();
        for (RuWords.Tagged t : tags) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(t.word()).append(':').append(t.tag());
        }
        return sb.toString();
    }

    static String tagProbString(MultiLayerNetwork evalNet, MultiLayerNetwork net,
                                List<String> words, List<RuWords.Tagged> tags) {
        INDArray out = probabilities(evalNet, net, words);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.size(); i++) {
            int pred = tags.get(i).tag().ordinal();
            if (i > 0) sb.append(' ');
            sb.append(words.get(i)).append(':').append(tags.get(i).tag())
              .append(String.format(Locale.ROOT, "(%.2f)", out.getDouble(0, pred, i)));
        }
        return sb.toString();
    }

    static INDArray probabilities(MultiLayerNetwork evalNet, MultiLayerNetwork net, List<String> words) {
        evalNet.setParams(net.params());
        INDArray out = evalNet.rnnTimeStep(features(words));
        evalNet.rnnClearPreviousState();
        return out;
    }

    static INDArray features(List<String> words) {
        INDArray f = Nd4j.zeros(1, vocab.size(), words.size());
        for (int i = 0; i < words.size(); i++) {
            Integer id = vocab.get(words.get(i));
            f.putScalar(new int[]{0, id == null ? 0 : id, i}, 1.0);
        }
        return f;
    }

    /** {средняя кросс-энтропия на слово, доля верных слов, доля описаний без единой ошибки}; confusion — если нужна. */
    static double[] eval(MultiLayerNetwork evalNet, MultiLayerNetwork net, List<Sample> data, int[][] confusion) {
        double loss = 0;
        long words = 0, correct = 0, sentOk = 0;
        for (Sample s : data) {
            List<String> w = DatasetGen.tokenize(s.text());
            INDArray out = probabilities(evalNet, net, w);
            boolean all = true;
            for (int i = 0; i < w.size(); i++) {
                int gold = s.tagged().get(i).tag().ordinal();
                loss -= Math.log(Math.max(out.getDouble(0, gold, i), 1e-12));
                int best = 0;
                for (int cc = 1; cc < TAGS.length; cc++) {
                    if (out.getDouble(0, cc, i) > out.getDouble(0, best, i)) best = cc;
                }
                words++;
                if (confusion != null) confusion[gold][best]++;
                if (best == gold) correct++;
                else all = false;
            }
            if (all) sentOk++;
        }
        return new double[]{loss / words, (double) correct / words, (double) sentOk / data.size()};
    }

    static void stats(PrintStream o, String name, List<Sample> data) {
        int min = Integer.MAX_VALUE, max = 0;
        long total = 0;
        Set<String> uniq = new HashSet<>();
        for (Sample s : data) {
            int n = s.tagged().size();
            min = Math.min(min, n);
            max = Math.max(max, n);
            total += n;
            uniq.add(s.text());
        }
        o.println(name + ": описаний " + data.size() + ", слов " + total + ", средняя длина "
                + String.format(Locale.ROOT, "%.1f", (double) total / data.size()) + ", длина " + min + ".." + max
                + ", различных текстов " + uniq.size());
    }

    static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
    }

    static PrintStream utf8(Path p) throws Exception {
        return new PrintStream(Files.newOutputStream(p), true, StandardCharsets.UTF_8);
    }
}
