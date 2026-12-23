package formulagen;

import java.util.List;

// список слов, размеченных ролями (Tag)
record TaggedSentence(List<RuWords.Tagged> words) {}

// интерфейс разметчика: последовательность русских слов → роли.
// Реализации: словарный (DictTagger) и нейросетевой (NnTagger)
interface WordTagger {
    List<RuWords.Tagged> tag(List<String> words) throws FormulaException;
}
