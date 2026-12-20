import formulagen.DatasetGen;
import formulagen.DatasetGen.Sample;
import formulagen.RuWords;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Кривая обучения внутри первой эпохи: та же конфигурация и тот же порядок
 * вызовов fit, что в NnTagger.train; замер метрик на train и на контрольной
 * выборке каждые STEP показов (и до первого показа).
 *
 * Запуск: java -Xmx3g NnCurve <каталог_результатов>
 */
public class NnCurve {

    static final int TRAIN_N = 2000;
    static final int HOLDOUT_N = 1500;
    static final int STEP = 50;
    static final long TRAIN_SEED = 42L;
    static final long HOLDOUT_SEED = 20261220L;
    static final int EXTRA_EPOCHS = 3;

    static Map<String, Integer> vocab;
    static RuWords.Tag[] TAGS = RuWords.Tag.values();

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of(args[0]);
        Files.createDirectories(outDir);
        PrintStream o = new PrintStream(Files.newOutputStream(outDir.resolve("nn_curve.tsv")), true, StandardCharsets.UTF_8);
        o.println("epoch\tseen\ttrain_loss\ttrain_word_acc\ttrain_sent_acc\tholdout_loss\tholdout_word_acc\tholdout_sent_acc");

        Class<?> c = Class.forName("formulagen.NnTagger");
        Constructor<?> ctor = c.getDeclaredConstructor();
        ctor.setAccessible(true);
        Method mConf = c.getDeclaredMethod("conf");
        mConf.setAccessible(true);
        Method mToDs = c.getDeclaredMethod("toDataSet", List.class, List.class);
        mToDs.setAccessible(true);
        Field fVocab = c.getDeclaredField("vocab");
        fVocab.setAccessible(true);
        Object tagger = ctor.newInstance();
        vocab = (Map<String, Integer>) fVocab.get(tagger);

        List<Sample> train = new DatasetGen(TRAIN_SEED).generate(TRAIN_N);
        List<Sample> holdout = new DatasetGen(HOLDOUT_SEED).generate(HOLDOUT_N);

        MultiLayerConfiguration cfg = (MultiLayerConfiguration) mConf.invoke(tagger);
        MultiLayerNetwork net = new MultiLayerNetwork(cfg);
        net.init();
        MultiLayerNetwork evalNet = new MultiLayerNetwork(cfg);
        evalNet.init();

        int total = 0;
        for (int e = 1; e <= 1 + EXTRA_EPOCHS; e++) {
            int i = 0;
            for (Sample s : train) {
                net.fit((DataSet) mToDs.invoke(tagger, DatasetGen.tokenize(s.text()), s.tagged()));
                total++;
                i++;
                boolean point = e == 1 && total % STEP == 0;
                if (point) line(o, evalNet, net, train, holdout, e, total);
            }
            if (e > 1 || total % STEP != 0) line(o, evalNet, net, train, holdout, e, total);
        }
        o.close();
        System.exit(0);
    }

    static void line(PrintStream o, MultiLayerNetwork evalNet, MultiLayerNetwork net,
                     List<Sample> train, List<Sample> holdout, int epoch, int seen) {
        double[] tr = eval(evalNet, net, train);
        double[] ho = eval(evalNet, net, holdout);
        o.println(String.format(Locale.ROOT, "%d\t%d\t%s\t%s\t%s\t%s\t%s\t%s", epoch, seen,
                fmt(tr[0]), fmt(tr[1]), fmt(tr[2]), fmt(ho[0]), fmt(ho[1]), fmt(ho[2])));
    }

    static INDArray probabilities(MultiLayerNetwork evalNet, MultiLayerNetwork net, List<String> words) {
        evalNet.setParams(net.params());
        INDArray f = Nd4j.zeros(1, vocab.size(), words.size());
        for (int i = 0; i < words.size(); i++) {
            Integer id = vocab.get(words.get(i));
            f.putScalar(new int[]{0, id == null ? 0 : id, i}, 1.0);
        }
        INDArray out = evalNet.rnnTimeStep(f);
        evalNet.rnnClearPreviousState();
        return out;
    }

    static double[] eval(MultiLayerNetwork evalNet, MultiLayerNetwork net, List<Sample> data) {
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
                if (best == gold) correct++;
                else all = false;
            }
            if (all) sentOk++;
        }
        return new double[]{loss / words, (double) correct / words, (double) sentOk / data.size()};
    }

    static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
    }
}
