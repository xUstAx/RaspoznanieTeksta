package formulagen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static formulagen.RuWords.Tagged;
import static formulagen.RuWords.Tag.*;

/**
 * Генератор синтетических обучающих примеров: русские описания формул,
 * в которых каждому слову заранее известна роль.
 *
 * На этих примерах обучается нейросеть (NnTagger); те же шаблоны служат
 * и для проверки словарного разметчика.
 */
public final class DatasetGen {

    /** Обучающий пример: текст + разметка каждого слова. */
    public record Sample(String text, List<Tagged> tagged) {}

    private final Random rnd;

    public DatasetGen(long seed) {
        this.rnd = new Random(seed);
    }

    private <T> T pick(T[] arr) {
        return arr[rnd.nextInt(arr.length)];
    }

    // --- элементарные выражения для аргументов ---

    /** Простое слагаемое: «икс», «два икс», «минус игрек». */
    private List<Tagged> simpleTerm() {
        List<Tagged> out = new ArrayList<>();
        if (rnd.nextBoolean()) out.add(DICT("минус"));
        out.add(DICT_VAR());
        if (rnd.nextInt(3) == 0) out.add(DICT_NUM());
        return out;
    }

    private Tagged DICT(String w) {
        return RuWords.DICT.get(w);
    }

    private Tagged DICT_VAR() {
        String[] vars = {"икс", "игрек", "зет", "а", "бэ", "ка", "эн", "эм"};
        return DICT(pick(vars));
    }

    private Tagged DICT_NUM() {
        String[] nums = {"два", "три", "пять", "семь", "десять"};
        return DICT(pick(nums));
    }

    /** Короткое выражение из 2–4 элементов. */
    private List<Tagged> expr() {
        List<Tagged> out = new ArrayList<>(simpleTerm());
        int ops = 1 + rnd.nextInt(2);
        for (int i = 0; i < ops; i++) {
            out.add(DICT(pick(new String[]{"плюс", "плюс", "минус", "умножить"})));
            out.addAll(simpleTerm());
        }
        return out;
    }

    // --- шаблоны конструкций ---

    private List<Tagged> frac() {
        List<Tagged> out = new ArrayList<>();
        int style = rnd.nextInt(3);
        if (style == 0) {
            out.add(DICT("дробь"));
            out.add(DICT("числитель"));
            out.addAll(expr());
            out.add(DICT("знаменатель"));
            out.addAll(expr());
        } else if (style == 1) {
            out.add(DICT("отношение"));
            out.addAll(expr());
            out.add(DICT("к"));
            out.addAll(expr());
        } else {
            out.addAll(expr());
            out.add(DICT("делить"));
            out.add(DICT("на"));
            out.addAll(expr());
        }
        return out;
    }

    private List<Tagged> sqrt() {
        List<Tagged> out = new ArrayList<>();
        if (rnd.nextBoolean()) out.add(DICT("квадратный"));
        out.add(DICT("корень"));
        out.add(DICT("из"));
        out.addAll(expr());
        return out;
    }

    private List<Tagged> rootN() {
        List<Tagged> out = new ArrayList<>();
        out.add(DICT("корень"));
        out.add(DICT("степени"));
        out.add(DICT_NUM());
        out.add(DICT("из"));
        out.addAll(expr());
        return out;
    }

    private List<Tagged> integral() {
        List<Tagged> out = new ArrayList<>();
        if (rnd.nextBoolean()) out.add(DICT("определенный"));
        out.add(DICT("интеграл"));
        out.add(DICT("от"));
        out.add(rnd.nextInt(4) == 0 ? DICT("бесконечность") : DICT_NUM());
        out.add(DICT("до"));
        out.add(rnd.nextInt(4) == 0 ? DICT("бесконечность") : DICT_NUM());
        out.add(DICT("от"));
        out.addAll(expr());
        return out;
    }

    private List<Tagged> sumProd() {
        List<Tagged> out = new ArrayList<>();
        out.add(DICT(rnd.nextBoolean() ? "сумма" : "произведение"));
        out.add(DICT("по"));
        out.add(DICT(pick(new String[]{"и", "ка", "эн", "эм"})));
        out.add(DICT("от"));
        out.add(DICT_NUM());
        out.add(DICT("до"));
        out.add(DICT_NUM());
        out.add(DICT("от"));
        out.addAll(expr());
        return out;
    }

    private List<Tagged> limit() {
        List<Tagged> out = new ArrayList<>();
        out.add(DICT("предел"));
        out.addAll(expr());
        out.add(DICT("при"));
        out.add(DICT("икс"));
        out.add(DICT("стремится"));
        out.add(DICT("к"));
        out.add(rnd.nextInt(3) == 0 ? DICT("бесконечность") : DICT(pick(new String[]{"ноль", "один", "два"})));
        return out;
    }

    private List<Tagged> power() {
        List<Tagged> out = new ArrayList<>(simpleTerm());
        int style = rnd.nextInt(3);
        if (style == 0) {
            out.add(DICT("в"));
            out.add(DICT("квадрате"));
        } else if (style == 1) {
            out.add(DICT("в"));
            out.add(DICT("кубе"));
        } else {
            out.add(DICT("в"));
            out.add(DICT("степени"));
            out.add(DICT_NUM());
        }
        return out;
    }

    /** Случайное описание одной конструкции (для обучения). */
    public Sample generate() {
        List<Tagged> words = switch (rnd.nextInt(7)) {
            case 0 -> frac();
            case 1 -> sqrt();
            case 2 -> rootN();
            case 3 -> integral();
            case 4 -> sumProd();
            case 5 -> limit();
            default -> power();
        };
        return new Sample(join(words), words);
    }

    private static String join(List<Tagged> words) {
        StringBuilder sb = new StringBuilder();
        for (Tagged t : words) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(t.word());
        }
        return sb.toString();
    }

    /** Набор из n примеров. */
    public List<Sample> generate(int n) {
        List<Sample> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(generate());
        return out;
    }

    /** Слово, число, знак или скобка описания (запятая между цифрами — десятичная: «3,14»). */
    private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile(
            "[0-9]+(?:[.,][0-9]+)?|[а-яА-ЯёЁa-zA-Z]+|<=|>="
                    + "|[()\\[\\]{};,≤≥≠≈→±∓∞·×*=+<>∂∇∀∃∈∉⊂∪∩∅≡‖⌊⌋⌈⌉\\-–]|[α-ωΑ-Ω]");

    /**
     * Разбивает описание на слова (нормализованные). Русские слова приводятся
     * к нижнему регистру, латинские имена остаются как написаны («Gamma»).
     * Дефис между латинской буквой или цифрой — знак минуса: «x-b» → «x минус b».
     */
    public static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        String s = text.replace('ё', 'е').replace('Ё', 'Е');
        java.util.regex.Matcher m = TOKEN.matcher(s);
        while (m.find()) {
            String w = m.group();
            if (w.matches("\\d+,\\d+")) w = w.replace(',', '.'); // десятичная запятая: «3,14»
            boolean dash = w.equals("-") || w.equals("–");
            if (dash) {
                boolean between = m.start() > 0 && m.end() < s.length()
                        && isLatinDigit(s.charAt(m.start() - 1)) && isLatinDigit(s.charAt(m.end()));
                if (between && !out.isEmpty() && out.get(out.size() - 1).matches("[a-zA-Z0-9.]+")) {
                    out.add("минус");
                }
                continue;
            }
            out.add(w.matches(".*[а-яА-Я].*") ? w.toLowerCase() : w);
        }
        return out;
    }

    private static boolean isLatinDigit(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9';
    }
}
