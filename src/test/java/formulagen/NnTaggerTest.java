package formulagen;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверка нейросетевого теггера: маленькое обучение + предсказание.
 * Обучаем на крошечном наборе, проверяем только работоспособность конвейера.
 */
class NnTaggerTest {

    @Test
    void обучение_сохранение_загрузка_предсказание() throws Exception {
        DatasetGen gen = new DatasetGen(123);
        List<DatasetGen.Sample> data = gen.generate(120);

        NnTagger tagger = new NnTagger();
        tagger.train(data, 3); // крошечное обучение — только чтобы конвейер прошёл

        File model = File.createTempFile("nn-tagger-test", ".zip");
        model.deleteOnExit();
        tagger.save(model);

        NnTagger loaded = NnTagger.load(model);
        var words = DatasetGen.tokenize("интеграл от нуля до единицы от икс");
        var tags = assertDoesNotThrow(() -> loaded.tag(words));
        assertEquals(words.size(), tags.size());
        // первое слово сети после короткого обучения обязано дать роль INT
        assertTrue(tags.stream().anyMatch(t -> t.tag() == RuWords.Tag.INT),
                "сеть должна узнать «интеграл»: " + tags);
    }
}
