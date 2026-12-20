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

    /** Незнакомые слова, пропущенные в последнем разборе. */
    private final List<String> skipped = new ArrayList<>();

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
        List<String> words = splitLatin(DatasetGen.tokenize(description));
        skipped.clear();
        if (words.isEmpty()) {
            throw new FormulaException("Описание пустое");
        }
        List<RuWords.Tagged> tagged = tagHybrid(words);
        return Assembler.assemble(tagged);
    }

    /**
     * Незнакомые слова последнего разбора, роли которых не угадала и сеть:
     * сборщик их пропустил, то есть формула построена без них.
     */
    public List<String> skippedWords() {
        return List.copyOf(skipped);
    }

    /**
     * Слитно написанные латинские буквы режутся так же, как в синтаксисе:
     * «4ac» → 4·a·c, «dx» → d·x, а имена функций и греческих букв
     * («sin», «alpha») остаются целиком.
     */
    private static List<String> splitLatin(List<String> words) {
        List<String> out = new ArrayList<>();
        for (String w : words) {
            if (w.length() > 1 && w.matches("[A-Za-z]+")) {
                for (int i = 0; i < w.length(); ) {
                    String kw = Lexer.longestKeyword(w, i);
                    if (kw != null) {
                        out.add(kw);
                        i += kw.length();
                    } else {
                        out.add(String.valueOf(w.charAt(i++)));
                    }
                }
            } else {
                out.add(w);
            }
        }
        return out;
    }

    /** Гибридная разметка: словарь, а для слов вне словаря — нейросеть. */
    private List<RuWords.Tagged> tagHybrid(List<String> words) {
        List<RuWords.Tagged> dictTags = dict.tag(words);
        List<Integer> unknown = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            if (dictTags.get(i).tag() == RuWords.Tag.O && !DictTagger.known(words.get(i))) {
                unknown.add(i);
            }
        }
        List<RuWords.Tagged> merged = dictTags;
        if (!unknown.isEmpty() && useNn) {
            // сеть размечает всё предложение — берём её ответы только для незнакомых слов
            try {
                List<RuWords.Tagged> nnTags = nn.tag(words);
                merged = new ArrayList<>(dictTags);
                for (int i : unknown) {
                    merged.set(i, nnTags.get(i));
                }
            } catch (RuntimeException e) {
                // сеть недоступна — обходимся словарём
            }
        }
        for (int i : unknown) {
            RuWords.Tagged t = merged.get(i);
            if (t.tag() == RuWords.Tag.O && t.payload().isEmpty()) skipped.add(words.get(i));
        }
        return merged;
    }

    /** Полная нейросетевая разметка (без словаря) — для отладки и демонстрации. */
    public List<RuWords.Tagged> tagWithNn(String description) {
        return nn.tag(DatasetGen.tokenize(description));
    }
}
