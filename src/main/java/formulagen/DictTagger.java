package formulagen;

import java.util.ArrayList;
import java.util.List;

/**
 * Словарный разметчик: каждое слово ищется в словаре RuWords.
 * Слова вне словаря остаются с ролью O (нейросетевой тегger умеет
 * угадывать их роль по контексту).
 */
final class DictTagger implements WordTagger {

    @Override
    public List<RuWords.Tagged> tag(List<String> words) {
        List<RuWords.Tagged> out = new ArrayList<>();
        for (String w : words) {
            RuWords.Tagged t = RuWords.DICT.get(w);
            out.add(t != null ? t : new RuWords.Tagged(w, RuWords.Tag.O, ""));
        }
        return out;
    }
}
