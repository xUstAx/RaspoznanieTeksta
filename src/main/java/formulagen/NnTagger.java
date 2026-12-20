package formulagen;

import org.deeplearning4j.nn.api.OptimizationAlgorithm;
import org.deeplearning4j.nn.conf.MultiLayerConfiguration;
import org.deeplearning4j.nn.conf.NeuralNetConfiguration;
import org.deeplearning4j.nn.conf.layers.LSTM;
import org.deeplearning4j.nn.conf.layers.RnnOutputLayer;
import org.deeplearning4j.nn.multilayer.MultiLayerNetwork;
import org.deeplearning4j.nn.weights.WeightInit;
import org.deeplearning4j.util.ModelSerializer;
import org.nd4j.linalg.activations.Activation;
import org.nd4j.linalg.api.ndarray.INDArray;
import org.nd4j.linalg.dataset.DataSet;
import org.nd4j.linalg.factory.Nd4j;
import org.nd4j.linalg.learning.config.Adam;
import org.nd4j.linalg.lossfunctions.LossFunctions;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Нейросетевой разметчик ролей слов (DL4J).
 *
 * Архитектура: эмбеддинг слова → LSTM → softmax по ролям (Tag) для каждого
 * слова последовательности. Обучается на синтетических описаниях
 * (DatasetGen), умеет угадывать роли слов, отсутствующих в словаре,
 * по контексту, и служит резервом для словарного разметчика.
 */
public final class NnTagger implements WordTagger {

    /** Роли в фиксированном порядке (индексы = номера классов сети). */
    static final RuWords.Tag[] TAGS = RuWords.Tag.values();

    /** Словарь: слово → индекс. */
    private final TreeMap<String, Integer> vocab = new TreeMap<>();
    private static final String UNK = "<unk>";

    private MultiLayerNetwork net;

    public NnTagger() {
        int id = 0;
        vocab.put(UNK, id++);
        // индекс слова должен быть одним и тем же в каждом запуске: порядок обхода Map.copyOf
        // зависит от случайной соли JVM, иначе модель, обученная в одном запуске, не грузится в другом
        for (String w : new java.util.TreeSet<>(RuWords.DICT.keySet())) vocab.put(w, id++);
    }

    public int vocabSize() {
        return vocab.size();
    }

    // --- обучение ---

    /** Обучает сеть на примерах. Возвращает финальное значение функции потерь. */
    public double train(List<DatasetGen.Sample> samples, int epochs) {
        net = new MultiLayerNetwork(conf());
        net.init();

        double loss = Double.NaN;
        for (int e = 0; e < epochs; e++) {
            for (DatasetGen.Sample s : samples) {
                net.fit(toDataSet(DatasetGen.tokenize(s.text()), s.tagged()));
            }
            loss = net.score();
        }
        return loss;
    }

    private MultiLayerConfiguration conf() {
        int nTags = TAGS.length;
        return new NeuralNetConfiguration.Builder()
                .seed(42)
                .optimizationAlgo(OptimizationAlgorithm.STOCHASTIC_GRADIENT_DESCENT)
                .updater(new Adam(0.01))
                .weightInit(WeightInit.XAVIER)
                .list()
                .layer(new LSTM.Builder()
                        .nIn(vocabSize()).nOut(64)
                        .activation(Activation.TANH)
                        .build())
                .layer(new RnnOutputLayer.Builder(LossFunctions.LossFunction.MCXENT)
                        .nIn(64).nOut(nTags)
                        .activation(Activation.SOFTMAX)
                        .build())
                .build();
    }

    /** Пример → DataSet: вход [1,vocab,L] one-hot, метки [1,nTags,L] one-hot. */
    private DataSet toDataSet(List<String> words, List<RuWords.Tagged> tagged) {
        int len = words.size();
        INDArray features = Nd4j.zeros(1, vocabSize(), len);
        INDArray labels = Nd4j.zeros(1, TAGS.length, len);
        for (int i = 0; i < len; i++) {
            features.putScalar(new int[]{0, indexOf(words.get(i)), i}, 1.0);
            labels.putScalar(new int[]{0, tagged.get(i).tag().ordinal(), i}, 1.0);
        }
        return new DataSet(features, labels);
    }

    private int indexOf(String word) {
        Integer id = vocab.get(word);
        return id != null ? id : 0; // 0 = UNK
    }

    // --- предсказание ---

    @Override
    public List<RuWords.Tagged> tag(List<String> words) {
        ensureTrained();
        int len = words.size();
        INDArray features = Nd4j.zeros(1, vocabSize(), len);
        for (int i = 0; i < len; i++) {
            features.putScalar(new int[]{0, indexOf(words.get(i)), i}, 1.0);
        }
        INDArray out = net.rnnTimeStep(features); // [1, nTags, L]
        List<RuWords.Tagged> res = new ArrayList<>(len);
        for (int i = 0; i < len; i++) {
            int best = 0;
            double bestP = -1;
            for (int c = 0; c < TAGS.length; c++) {
                double p = out.getDouble(0, c, i);
                if (p > bestP) { bestP = p; best = c; }
            }
            RuWords.Tag tag = TAGS[best];
            String payload = tag == RuWords.Tag.NUM || tag == RuWords.Tag.VAR || tag == RuWords.Tag.FUNC
                    ? payloadFor(word(words, i), tag)
                    : "";
            res.add(new RuWords.Tagged(words.get(i), tag, payload));
        }
        net.rnnClearPreviousState();
        return res;
    }

    private static String word(List<String> words, int i) {
        return i < words.size() ? words.get(i) : "";
    }

    /** Для знакомых слов берём payload из словаря, для новых — эвристику. */
    private static String payloadFor(String word, RuWords.Tag tag) {
        RuWords.Tagged known = RuWords.DICT.get(word);
        if (known != null && known.tag() == tag) return known.payload();
        return ""; // незнакомое слово роли NUM/VAR/FUNC — обработает словарный резерв
    }

    private void ensureTrained() {
        if (net == null) {
            throw new IllegalStateException("Сеть не обучена: сначала вызовите train(...)");
        }
    }

    // --- сохранение и загрузка ---

    /** Сохраняет обученную сеть в файл. */
    public void save(File file) throws IOException {
        if (net != null) ModelSerializer.writeModel(net, file, true);
    }

    /** Загружает сеть из файла. */
    public static NnTagger load(File file) throws IOException {
        NnTagger t = new NnTagger();
        t.net = ModelSerializer.restoreMultiLayerNetwork(file);
        return t;
    }

    /** Подменяет внутреннюю сеть сетью другого теггера (после load). */
    void swapFrom(NnTagger other) {
        this.net = other.net;
    }
}
