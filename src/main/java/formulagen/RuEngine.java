package formulagen;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Движок разбора русских описаний.
 *
 * Гибридная схема: слова, известные словарю, размечаются словарём;
 * для незнакомых слов (или если пользователь включил нейрорежим) подключается
 * нейросеть, обученная на синтетических описаниях. Далее Assembler собирает
 * AST размеченной последовательности.
 */
public final class RuEngine {

    private final DictTagger dict = new DictTagger();
    private final NnTagger nn;
    private boolean useNn = true;

    public RuEngine() {
        this.nn = new NnTagger();
    }

    /** Включает/выключает нейросетевой резерв. */
    public void setUseNn(boolean useNn) {
        this.useNn = useNn;
    }

    /** Обучает нейросеть. Возвращает финальную ошибку на обучении. */
    public double trainNn(List<DatasetGen.Sample> samples, int epochs) {
        return nn.train(samples, epochs);
    }

    /** Обучает и сохраняет сеть в файл. */
    public double trainNn(List<DatasetGen.Sample> samples, int epochs, File modelFile) throws IOException {
        double loss = nn.train(samples, epochs);
        nn.save(modelFile);
        return loss;
    }

    /** Загружает обученную сеть. */
    public void loadNn(File modelFile) throws IOException {
        NnTagger loaded = NnTagger.load(modelFile);
        nn.swapFrom(loaded);
    }

    // --- разбор ---

    /** Русское описание → AST. Бросает FormulaException, если разобрать не удалось. */
    public Ast.Row parse(String description) {
        List<String> words = DatasetGen.tokenize(description);
        if (words.isEmpty()) {
            throw new FormulaException("Описание пустое");
        }
        List<RuWords.Tagged> tagged = tagHybrid(words);
        return Assembler.assemble(tagged);
    }

    /** Гибридная разметка: словарь, а для слов вне словаря — нейросеть. */
    private List<RuWords.Tagged> tagHybrid(List<String> words) {
        List<RuWords.Tagged> dictTags = dict.tag(words);
        List<Integer> unknown = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            if (dictTags.get(i).tag() == RuWords.Tag.O
                    && RuWords.DICT.get(words.get(i)) == null) {
                unknown.add(i);
            }
        }
        if (unknown.isEmpty() || !useNn) {
            return dictTags;
        }
        // сеть размечает всё предложение — берём её ответы только для незнакомых слов
        List<RuWords.Tagged> nnTags;
        try {
            nnTags = nn.tag(words);
        } catch (RuntimeException e) {
            return dictTags; // сеть недоступна — обходимся словарём
        }
        List<RuWords.Tagged> merged = new ArrayList<>(dictTags);
        for (int i : unknown) {
            RuWords.Tagged t = nnTags.get(i);
            merged.set(i, t);
        }
        return merged;
    }

    /** Полная нейросетевая разметка (без словаря) — для отладки и демонстрации. */
    public List<RuWords.Tagged> tagWithNn(String description) {
        return nn.tag(DatasetGen.tokenize(description));
    }
}
