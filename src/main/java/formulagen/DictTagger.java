package formulagen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static formulagen.RuWords.Tag.*;

// словарный разметщик: каждое слово ищется в словаре RuWords
//
// кроме словаря узнаются вещи которых в нём нет: латинские буквы, цифры и знаки
// написанные прямо в тексте («x», «2», «≤»), греческие буквы и функции по имени
// («alpha», «sin»), скобки. для этого есть своя таблица EXTRA, сам словарь RuWords
// трогать нельзя потому что на его словах обучена сеть. совсем незнакомые слова
// остаются с ролью O, их роль потом пробует угадать нейросеть
final class DictTagger implements WordTagger {

    // слова, которых нет в RuWords
    private static final Map<String, RuWords.Tagged> EXTRA = buildExtra();

    // знаки и скобки: запись в тексте → роль с payload
    private static final Map<String, RuWords.Tagged> SIGNS = buildSigns();

    private static void d(Map<String, RuWords.Tagged> m, String w, RuWords.Tag t, String p) {
        m.put(w, new RuWords.Tagged(w, t, p));
    }

    private static Map<String, RuWords.Tagged> buildExtra() {
        Map<String, RuWords.Tagged> m = new TreeMap<>();
        // порядковые числительные в степени: «корень третьей степени», «икс в третьей степени»
        d(m, "второй", POW, "2");
        d(m, "третьей", POW, "3");
        d(m, "третей", POW, "3");
        d(m, "шестой", POW, "6");
        d(m, "седьмой", POW, "7");
        d(m, "восьмой", POW, "8");
        d(m, "девятой", POW, "9");
        // числительное «один» в падежах: «от одного до десяти», «стремится к одному»
        d(m, "одного", NUM, "1");
        d(m, "одному", NUM, "1");
        // граница фразы («… в квадрате, это разделить на …») и слово-заполнитель
        d(m, "это", O, "это");
        d(m, "с", O, "");
        d(m, "со", O, "");
        // маркеры конструкций: роль O с payload — как «числитель», «знаменатель», «из»
        d(m, "индекс", O, "индекс");
        d(m, "индексом", O, "индекс");
        d(m, "модуль", O, "модуль");
        d(m, "чертой", O, "черта");
        d(m, "вектором", O, "вектор");
        d(m, "шляпкой", O, "шляпка");
        d(m, "тильдой", O, "тильда");
        d(m, "криволинейный", O, "криволинейный");
        d(m, "запятая", O, "запятая"); // знак «,» в индексе: «икс с индексом (и запятая жэ)»
        // пары скобок-ограничителей: «норма (икс)», «пол (икс)», «потолок (икс)»
        d(m, "норма", O, "норма");
        d(m, "пол", O, "пол");
        d(m, "потолок", O, "потолок");
        // значки над буквой: «икс с точкой / с двумя точками / с тремя точками / с ударением / с грависом / с галочкой / с бревисом»
        d(m, "точкой", O, "точка");
        d(m, "точками", O, "точки");
        d(m, "двумя", O, "двумя");
        d(m, "тремя", O, "тремя");
        d(m, "ударением", O, "ударение");
        d(m, "штрихом", O, "ударение"); // так тоже говорили об ударении, когда оно называлось штрихом
        // производная штрихом и факториал: «эф штрих», «эф двойной штрих», «эн факториал»
        d(m, "штрих", O, "штрих");
        d(m, "производная", O, "производная");
        d(m, "факториал", O, "факториал");
        // система уравнений и совокупность: «система уравнений (икс плюс игрек равно три; икс минус игрек равно один)»
        d(m, "система", O, "система");
        d(m, "совокупность", O, "совокупность");
        d(m, "уравнение", O, "");
        d(m, "уравнения", O, "");
        d(m, "уравнений", O, "");
        d(m, "грависом", O, "гравис");
        d(m, "галочкой", O, "галочка");
        d(m, "бревисом", O, "бревис");
        // виды интеграла: «тройной интеграл», «поверхностный интеграл», «объемный интеграл»
        d(m, "тройной", O, "тройной");
        d(m, "поверхностный", O, "поверхностный");
        d(m, "объемный", O, "объемный");
        // большие операторы и операции с условием снизу (payload — знак или имя)
        d(m, "копроизведение", PROD, "\u2210");
        d(m, "объединение", SUM, "\u222A");
        d(m, "пересечение", SUM, "\u2229");
        d(m, "максимум", LIM, "max");
        d(m, "минимум", LIM, "min");
        d(m, "супремум", LIM, "sup");
        d(m, "инфимум", LIM, "inf");
        // матрица и определитель: «матрица (а, бэ; це, дэ)»
        d(m, "матрица", O, "матрица");
        d(m, "определитель", O, "определитель");
        d(m, "без", O, "без");       // «матрица без скобок»
        d(m, "скобок", O, "скобок");
        return Map.copyOf(m);
    }

    private static Map<String, RuWords.Tagged> buildSigns() {
        Map<String, RuWords.Tagged> m = new HashMap<>();
        d(m, "+", ADD, "+");
        d(m, "-", SUB, "\u2212");
        d(m, "*", MUL, "\u22C5");
        d(m, "\u00B7", MUL, "\u22C5");       // ·
        d(m, "\u00D7", MUL, "\u00D7");       // ×
        d(m, "=", EQ, "=");
        // остальные знаки — операторы с ролью O (в словаре так же: «больше» → «>»)
        for (String g : new String[]{"<", ">", "\u2264", "\u2265", "\u2260", "\u2248", "\u2192",
                "\u00B1", "\u2213", "\u221E", "\u2202", "\u2207", "\u2200", "\u2203", "\u2208",
                "\u2209", "\u2282", "\u222A", "\u2229", "\u2205", "\u2261"}) {
            d(m, g, O, g);
        }
        d(m, "<=", O, "\u2264");
        d(m, ">=", O, "\u2265");
        // факториал и штрих производной, набранные в русском тексте: «n!», «f'(x)»
        d(m, "!", O, "факториал");
        d(m, "'", O, "штрих");
        d(m, "\u2032", O, "штрих");
        // скобки и граница фразы; черта определителя в тексте не значит ничего — сам символ «определитель» уже означает
        for (String b : new String[]{"(", ")", "[", "]", "{", "}", ",", ";"}) d(m, b, O, b);
        d(m, "|", O, "");
        // парные ограничители-символы: ‖ … ‖, ⌊ … ⌋, ⌈ … ⌉
        for (String g : new String[]{"\u2016", "\u230A", "\u230B", "\u2308", "\u2309"}) d(m, g, O, g);
        return Map.copyOf(m);
    }

    @Override
    public List<RuWords.Tagged> tag(List<String> words) {
        List<RuWords.Tagged> out = new ArrayList<>();
        for (String w : words) out.add(tagOf(w));
        return out;
    }

    // роль одного слова: EXTRA → словарь → знаки → буквы и цифры в тексте → незнакомое (O)
    static RuWords.Tagged tagOf(String w) {
        RuWords.Tagged t = EXTRA.get(w); // EXTRA может и уточнять словарное слово («криволинейный»)
        if (t == null) t = RuWords.DICT.get(w);
        if (t == null) t = SIGNS.get(w);
        if (t != null) return t;
        if (w.matches("[0-9]+(?:\\.[0-9]+)?")) return new RuWords.Tagged(w, NUM, w);
        if (w.length() == 1) {
            char c = w.charAt(0);
            boolean latin = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
            if (latin || isGreek(c)) return new RuWords.Tagged(w, VAR, w);
        }
        String lower = w.toLowerCase(Locale.ROOT);
        String greek = Lexer.GREEK.get(w);
        if (greek != null) return new RuWords.Tagged(w, VAR, w); // payload — имя: «Gamma» и «gamma» различаются
        greek = Lexer.GREEK.get(lower);
        if (greek != null) return new RuWords.Tagged(w, VAR, lower);
        String fn = Lexer.FUNCS.get(w);
        if (fn == null) fn = Lexer.FUNCS.get(lower);
        if (fn != null) return new RuWords.Tagged(w, FUNC, fn);
        return new RuWords.Tagged(w, O, "");
    }

    // знакомо ли слово теггеру: незнакомые в нейрорежиме размечает сеть (знаки и скобки — знакомые)
    static boolean known(String w) {
        RuWords.Tagged t = tagOf(w);
        return t.tag() != O || RuWords.DICT.containsKey(w) || EXTRA.containsKey(w) || SIGNS.containsKey(w);
    }

    // имя греческой буквы в словаре лексера («α» → alpha); чего нет — возвращается как есть
    static String greekName(String glyph) {
        for (Map.Entry<String, String> e : new TreeMap<>(Lexer.GREEK).entrySet()) {
            if (e.getValue().equals(glyph)) return e.getKey();
        }
        return glyph;
    }

    private static boolean isGreek(char c) {
        return c >= '\u0391' && c <= '\u03C9';
    }
}
