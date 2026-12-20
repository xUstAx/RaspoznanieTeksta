package formulagen;

import java.util.List;

/** Список слов, размеченных ролями (Tag). */
record TaggedSentence(List<RuWords.Tagged> words) {}

/**
 * Интерфейс разметчика: последовательность русских слов → роли.
 * Реализации: словарный (DictTagger) и нейросетевой (NnTagger).
 */
interface WordTagger {
    List<RuWords.Tagged> tag(List<String> words) throws FormulaException;
}
