package formulagen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Лексер текстового описания формулы.
 *
 * Разбирает входную строку на токены: числа, имена (переменные, греческие
 * буквы, функции, ключевые слова), операторы и скобки. Греческие буквы
 * и символы узнаются по именам (alpha, pi, infty, to, le, ...) с выбором
 * самого длинного совпадения в каждой позиции.
 */
final class Lexer {

    /** Тип токена. */
    enum Kind { NUM, NAME, OPER, CARET, UNDERSCORE, LBRACE, RBRACE, LPAREN, RPAREN, LBRACK, RBRACK }

    record Token(Kind kind, String text, int pos) {}

    // --- словари символов (имя -> юникод) ---

    static final Map<String, String> GREEK = buildGreek();
    static final Map<String, String> FUNCS = buildFuncs();
    static final Map<String, String> SYMBOLS = buildSymbols();
    static final Map<String, String> BIGOPS = Map.ofEntries(
            Map.entry("int", "\u222B"),      // ∫
            Map.entry("iint", "\u222C"),     // ∬
            Map.entry("iiint", "\u222D"),    // ∭
            Map.entry("oint", "\u222E"),     // ∮
            Map.entry("oiint", "\u222F"),    // ∯
            Map.entry("oiiint", "\u2230"),   // ∰
            Map.entry("sum", "\u2211"),      // ∑
            Map.entry("prod", "\u220F"),     // ∏
            Map.entry("coprod", "\u2210"),   // ∐
            Map.entry("bigcup", "\u222A"),   // ∪
            Map.entry("bigcap", "\u2229"));  // ∩
    static final String LIM = "lim";

    /** Операции, у которых условие пишется под знаком: lim и max/min/sup/inf (те же имена — в FUNCS). */
    static final List<String> UNDER_OPS = List.of("max", "min", "sup", "inf");

    /** Все ключевые слова сразу: для выбора самого длинного совпадения. */
    private static final TreeMap<String, String> ALL_KEYWORDS = new TreeMap<>();

    static {
        ALL_KEYWORDS.putAll(GREEK);
        ALL_KEYWORDS.putAll(FUNCS);
        ALL_KEYWORDS.putAll(SYMBOLS);
        ALL_KEYWORDS.putAll(BIGOPS);
        ALL_KEYWORDS.put(LIM, LIM);
        // ключевые слова конструкций
        for (String kw : new String[]{
                "frac", "sqrt", "root", "abs", "norm", "floor", "ceil",
                "bar", "vec", "hat", "tilde", "dot", "ddot", "dddot", "acute", "grave", "check", "breve",
                "matrix", "pmatrix", "bmatrix", "Bmatrix", "vmatrix"}) {
            ALL_KEYWORDS.put(kw, kw);
        }
    }

    private static Map<String, String> buildGreek() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        put(m, "alpha", "\u03B1", "Alpha", "\u0391");
        put(m, "beta", "\u03B2", "Beta", "\u0392");
        put(m, "gamma", "\u03B3", "Gamma", "\u0393");
        put(m, "delta", "\u03B4", "Delta", "\u0394");
        put(m, "epsilon", "\u03B5", "varepsilon", "\u03B5");
        put(m, "zeta", "\u03B6");
        put(m, "eta", "\u03B7");
        put(m, "theta", "\u03B8", "Theta", "\u0398");
        put(m, "iota", "\u03B9");
        put(m, "kappa", "\u03BA");
        put(m, "lambda", "\u03BB", "Lambda", "\u039B");
        put(m, "mu", "\u03BC");
        put(m, "nu", "\u03BD");
        put(m, "xi", "\u03BE", "Xi", "\u039E");
        put(m, "omicron", "\u03BF");
        put(m, "pi", "\u03C0", "Pi", "\u03A0");
        put(m, "rho", "\u03C1");
        put(m, "sigma", "\u03C3", "Sigma", "\u03A3");
        put(m, "tau", "\u03C4");
        put(m, "upsilon", "\u03C5", "Upsilon", "\u03A5");
        put(m, "phi", "\u03C6", "Phi", "\u03A6");
        put(m, "varphi", "\u03D5");
        put(m, "chi", "\u03C7");
        put(m, "psi", "\u03C8", "Psi", "\u03A8");
        put(m, "omega", "\u03C9", "Omega", "\u03A9");
        return Map.copyOf(m);
    }

    private static void put(Map<String, String> m, String n1, String u1) {
        m.put(n1, u1);
    }

    private static void put(Map<String, String> m, String n1, String u1, String n2, String u2) {
        m.put(n1, u1);
        if (n2 != null) m.put(n2, u2);
    }

    private static Map<String, String> buildFuncs() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (String f : new String[]{
                "sin", "cos", "tan", "cot", "sec", "csc",
                "arcsin", "arccos", "arctan",
                "sinh", "cosh", "tanh",
                "ln", "log", "lg", "exp",
                "max", "min", "sup", "inf", "det", "gcd", "mod", "deg"}) {
            m.put(f, f);
        }
        return Map.copyOf(m);
    }

    private static Map<String, String> buildSymbols() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put("infty", "\u221E");
        m.put("oo", "\u221E");
        m.put("to", "\u2192");
        m.put("times", "\u00D7");
        m.put("cdot", "\u22C5");
        m.put("pm", "\u00B1");
        m.put("mp", "\u2213");
        m.put("ne", "\u2260");
        m.put("le", "\u2264");
        m.put("ge", "\u2265");
        m.put("approx", "\u2248");
        m.put("equiv", "\u2261");
        m.put("partial", "\u2202");
        m.put("nabla", "\u2207");
        m.put("forall", "\u2200");
        m.put("exists", "\u2203");
        m.put("in", "\u2208");
        m.put("notin", "\u2209");
        m.put("subset", "\u2282");
        m.put("cup", "\u222A");
        m.put("cap", "\u2229");
        m.put("emptyset", "\u2205");
        return Map.copyOf(m);
    }

    /** Разбирает входную строку на список токенов. Бросает FormulaException. */
    static List<Token> tokenize(String src) {
        List<Token> out = new ArrayList<>();
        int i = 0;
        int n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }

            // числа: 12, 3.14, 0.5
            if (Character.isDigit(c)) {
                int start = i;
                while (i < n && (Character.isDigit(src.charAt(i)) || src.charAt(i) == '.')) i++;
                out.add(new Token(Kind.NUM, src.substring(start, i), start));
                continue;
            }

            // многосимвольные операторы
            if (src.startsWith("<=", i)) { out.add(new Token(Kind.OPER, "\u2264", i)); i += 2; continue; }
            if (src.startsWith(">=", i)) { out.add(new Token(Kind.OPER, "\u2265", i)); i += 2; continue; }
            if (src.startsWith("!=", i)) { out.add(new Token(Kind.OPER, "\u2260", i)); i += 2; continue; }
            if (src.startsWith("->", i)) { out.add(new Token(Kind.OPER, "\u2192", i)); i += 2; continue; }

            // одиночные операторы и служебные символы
            switch (c) {
                case '+' -> out.add(new Token(Kind.OPER, "+", i++));
                case '-' -> out.add(new Token(Kind.OPER, "\u2212", i++)); // типографский минус
                case '*' -> out.add(new Token(Kind.OPER, "\u22C5", i++)); // точка умножения
                case '=' -> out.add(new Token(Kind.OPER, "=", i++));
                case '/' -> out.add(new Token(Kind.OPER, "/", i++));
                case '<' -> out.add(new Token(Kind.OPER, "<", i++));
                case '>' -> out.add(new Token(Kind.OPER, ">", i++));
                case '^' -> out.add(new Token(Kind.CARET, "^", i++));
                case '_' -> out.add(new Token(Kind.UNDERSCORE, "_", i++));
                case '{' -> out.add(new Token(Kind.LBRACE, "{", i++));
                case '}' -> out.add(new Token(Kind.RBRACE, "}", i++));
                case '(' -> out.add(new Token(Kind.LPAREN, "(", i++));
                case ')' -> out.add(new Token(Kind.RPAREN, ")", i++));
                case '[' -> out.add(new Token(Kind.LBRACK, "[", i++));
                case ']' -> out.add(new Token(Kind.RBRACK, "]", i++));
                case ',' -> out.add(new Token(Kind.OPER, ",", i++));
                case ';' -> out.add(new Token(Kind.OPER, ";", i++));
                case '!' -> throw new FormulaException(
                        "Одиночный «!» не поддерживается (для «не равно» пишите !=), позиция " + i);
                default -> {
                    if (Character.isLetter(c)) {
                        // имя: самое длинное ключевое слово либо одиночная буква
                        String kw = longestKeyword(src, i);
                        if (kw != null) {
                            out.add(new Token(Kind.NAME, kw, i));
                            i += kw.length();
                        } else {
                            out.add(new Token(Kind.NAME, String.valueOf(c), i));
                            i++;
                        }
                    } else {
                        throw new FormulaException(
                                "Непонятный символ «" + c + "» на позиции " + i);
                    }
                }
            }
        }
        return out;
    }

    /** Самое длинное ключевое слово, начинающееся на позиции from, или null. */
    static String longestKeyword(String src, int from) {
        String best = null;
        // перебираем все возможные длины от длинных к коротким
        for (int len = Math.min(10, src.length() - from); len >= 2; len--) {
            String cand = src.substring(from, from + len);
            if (ALL_KEYWORDS.containsKey(cand)) { best = cand; break; }
        }
        if (best == null && ALL_KEYWORDS.containsKey(src.substring(from, from + 1))) {
            best = src.substring(from, from + 1);
        }
        return best;
    }

    private Lexer() {}
}
