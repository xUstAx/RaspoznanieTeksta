package formulagen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Генератор синтетических данных: примеры полные, разметка согласована. */
class DatasetGenTest {

    @Test
    void примеры_содержат_конструкцию() {
        DatasetGen gen = new DatasetGen(42);
        for (DatasetGen.Sample s : gen.generate(100)) {
            assertFalse(s.text().isBlank());
            assertFalse(s.tagged().isEmpty());
            // среди слов должна быть хотя бы одна конструкция или число/переменная
            boolean hasContent = s.tagged().stream().anyMatch(t ->
                    t.tag() != RuWords.Tag.O || !t.payload().isEmpty());
            assertTrue(hasContent, "пустой пример: " + s.text());
        }
    }

    @Test
    void все_слова_из_словаря() {
        DatasetGen gen = new DatasetGen(7);
        for (DatasetGen.Sample s : gen.generate(200)) {
            for (RuWords.Tagged t : s.tagged()) {
                assertTrue(RuWords.DICT.containsKey(t.word()),
                        "слово не из словаря: " + t.word() + " в «" + s.text() + "»");
            }
        }
    }

    @Test
    void словарный_разметчик_не_теряет_роли() {
        DictTagger tagger = new DictTagger();
        var words = DatasetGen.tokenize("интеграл от нуля до единицы от икс в квадрате");
        var tagged = assertDoesNotThrow(() -> tagger.tag(words));
        assertTrue(tagged.stream().anyMatch(t -> t.tag() == RuWords.Tag.INT));
        assertTrue(tagged.stream().anyMatch(t -> t.tag() == RuWords.Tag.POW));
    }
}
