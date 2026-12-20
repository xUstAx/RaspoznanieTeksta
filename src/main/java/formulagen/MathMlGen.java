package formulagen;

import java.util.List;
import java.util.Map;

/**
 * Генератор Presentation MathML из AST формулы.
 *
 * Выдаёт <math xmlns="http://www.w3.org/1998/Math/MathML">…</math> в тех видах
 * записи, из которых Word (и офисный конвертер MML2OMML.XSL) собирает родные
 * объекты уравнения: скобка — <mfenced>, функция — имя + знак применения +
 * аргумент, пределы больших операторов — msub/msup, условие снизу — munder,
 * матрица — mtable. Пустое поле — пустой <mrow/>: Word показывает на его месте
 * рамку-заполнитель.
 */
public final class MathMlGen {

    /** Невидимый знак «применение функции»: по нему конвертер собирает объект «Функция» Word. */
    private static final String FUNC_APPLY = "\u2061";

    /** Значок над выражением для каждого акцента. */
    private static final Map<String, String> ACCENTS = Map.ofEntries(
            Map.entry("bar", "\u00AF"),      // ¯ черта
            Map.entry("vec", "\u2192"),      // → вектор
            Map.entry("hat", "\u005E"),      // ^ шляпка
            Map.entry("tilde", "\u007E"),    // ~ тильда
            Map.entry("dot", "\u02D9"),      // ˙ точка
            Map.entry("ddot", "\u00A8"),     // ¨ две точки
            Map.entry("dddot", "\u20DB"),    // ⃛ три точки
            Map.entry("acute", "\u00B4"),    // ´ штрих
            Map.entry("grave", "\u0060"),    // ` гравис
            Map.entry("check", "\u02C7"),    // ˇ галочка
            Map.entry("breve", "\u02D8"));   // ˘ бревис

    /** Полный документ MathML для строки формулы. */
    public static String toMathMl(Ast.Row row) {
        return "<math xmlns=\"http://www.w3.org/1998/Math/MathML\">"
                + gen(row) + "</math>";
    }

    /** Разбор текстового описания + генерация MathML одним вызовом. */
    public static String fromDescription(String description) {
        return toMathMl(Parser.parse(description));
    }

    // --- генерация по узлам ---

    private static String gen(Ast node) {
        if (node instanceof Ast.Row r) return genRow(r);
        if (node instanceof Ast.Num n) return tag("mn", esc(n.text()));
        if (node instanceof Ast.Ident id) {
            return tag("mi", esc(id.unicode()));
        }
        if (node instanceof Ast.Func f) {
            return "<mi mathvariant=\"normal\">" + esc(f.name()) + "</mi>";
        }
        if (node instanceof Ast.Oper op) return tag("mo", esc(op.unicode()));
        if (node instanceof Ast.Frac f) {
            return "<mfrac>" + gen(f.num()) + gen(f.den()) + "</mfrac>";
        }
        if (node instanceof Ast.Sqrt s) return "<msqrt>" + gen(s.arg()) + "</msqrt>";
        if (node instanceof Ast.Root r) {
            return "<mroot>" + gen(r.arg()) + gen(r.index()) + "</mroot>";
        }
        if (node instanceof Ast.Group g) return fenced(g.open(), g.inner(), g.close());
        if (node instanceof Ast.Matrix m) return genMatrix(m);
        if (node instanceof Ast.Script s) return genScript(s);
        if (node instanceof Ast.BigOp b) return genBigOp(b);
        if (node instanceof Ast.Accent a) return genAccent(a);
        throw new IllegalStateException("Неизвестный узел AST: " + node.getClass());
    }

    /** Строка элементов; пустая строка — пустой <mrow/> (пустое поле-заполнитель). */
    private static String genRow(Ast.Row row) {
        List<Ast> items = row.items();
        if (items.isEmpty()) return "<mrow/>";
        boolean wrap = items.size() > 1;
        StringBuilder sb = new StringBuilder(wrap ? "<mrow>" : "");
        for (int i = 0; i < items.size(); i++) {
            // за интегралом, суммой и произведением остаток строки — одно целое: конвертер
            // делает его телом большого оператора, как в блоке «выражение»
            if (i > 0 && nary(items.get(i - 1)) && i < items.size() - 1) {
                sb.append(gen(new Ast.Row(items.subList(i, items.size()))));
                break;
            }
            if (call(items, i)) {
                sb.append(funcApply(items.get(i), (Ast.Group) items.get(i + 1)));
                i++;
                continue;
            }
            sb.append(gen(items.get(i)));
        }
        return wrap ? sb.append("</mrow>").toString() : sb.toString();
    }

    /**
     * Интеграл, сумма, произведение — с пределами или без: у них в Word есть тело.
     * Пределы сбоку лежат не в самом знаке, а в узле индекса над ним.
     */
    private static boolean nary(Ast node) {
        if (node instanceof Ast.Script s) node = s.base();
        return node instanceof Ast.BigOp b && !b.under();
    }

    /** Имя функции (может быть с индексом: log₂) и сразу за ним аргумент в круглых скобках. */
    private static boolean call(List<Ast> items, int i) {
        if (i + 1 >= items.size() || !(items.get(i + 1) instanceof Ast.Group g) || g.open() != '(') return false;
        Ast head = items.get(i);
        if (head instanceof Ast.Script s) head = s.base();
        return head instanceof Ast.Func;
    }

    private static String funcApply(Ast name, Ast.Group args) {
        return "<mrow><mrow>" + gen(name) + "</mrow><mo>" + FUNC_APPLY + "</mo>"
                + fenced('(', args.inner(), ')') + "</mrow>";
    }

    private static String genScript(Ast.Script s) {
        String base = gen(s.base());
        if (s.sub() != null && s.sup() != null) {
            return "<msubsup>" + base + gen(s.sub()) + gen(s.sup()) + "</msubsup>";
        }
        if (s.sub() != null) return "<msub>" + base + gen(s.sub()) + "</msub>";
        return "<msup>" + base + gen(s.sup()) + "</msup>";
    }

    private static String genBigOp(Ast.BigOp b) {
        String sign = tag("mo", esc(b.unicode()));
        if (b.under()) {
            // lim, max, min, sup, inf: условие снизу — «Предел снизу» Word
            return b.sub() == null ? sign : "<munder>" + sign + gen(b.sub()) + "</munder>";
        }
        if (b.sub() != null && b.sup() != null) {
            return "<msubsup>" + sign + gen(b.sub()) + gen(b.sup()) + "</msubsup>";
        }
        if (b.sub() != null) return "<msub>" + sign + gen(b.sub()) + "</msub>";
        if (b.sup() != null) return "<msup>" + sign + gen(b.sup()) + "</msup>";
        return sign;
    }

    private static String genAccent(Ast.Accent a) {
        String mark = ACCENTS.get(a.kind());
        if (mark == null) throw new IllegalStateException("Неизвестный акцент: " + a.kind());
        return "<mover accent=\"true\">" + gen(a.arg()) + tag("mo", mark) + "</mover>";
    }

    /** Выражение в паре скобок: конвертер собирает из него объект «Скобка» Word с полем внутри. */
    private static String fenced(char open, Ast inner, char close) {
        return "<mfenced open=\"" + esc(String.valueOf(open)) + "\" close=\""
                + esc(String.valueOf(close)) + "\">" + gen(inner) + "</mfenced>";
    }

    /** Матрица: таблица клеток в тех же скобках (без скобок — открытый 0). */
    private static String genMatrix(Ast.Matrix m) {
        StringBuilder sb = new StringBuilder("<mrow>");
        if (m.open() != 0) {
            sb.append("<mfenced open=\"").append(esc(String.valueOf(m.open())))
                    .append("\" close=\"").append(esc(String.valueOf(m.close()))).append("\">");
        }
        sb.append("<mtable>");
        for (List<Ast> row : m.rows()) {
            sb.append("<mtr>");
            for (Ast cell : row) sb.append("<mtd>").append(gen(cell)).append("</mtd>");
            sb.append("</mtr>");
        }
        sb.append("</mtable>");
        if (m.open() != 0) sb.append("</mfenced>");
        return sb.append("</mrow>").toString();
    }

    private static String tag(String name, String content) {
        return "<" + name + ">" + content + "</" + name + ">";
    }

    private static String esc(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Линейная (плоская) запись формулы для текстового буфера обмена. */
    public static String toLinear(Ast.Row row) {
        StringBuilder sb = new StringBuilder();
        linear(row, sb);
        return sb.toString();
    }

    private static void linear(Ast node, StringBuilder sb) {
        if (node instanceof Ast.Row r) {
            for (Ast item : r.items()) linear(item, sb);
        } else if (node instanceof Ast.Num n) {
            sb.append(n.text());
        } else if (node instanceof Ast.Ident id) {
            sb.append(id.unicode());
        } else if (node instanceof Ast.Func f) {
            sb.append(f.name());
        } else if (node instanceof Ast.Oper op) {
            sb.append(op.unicode());
        } else if (node instanceof Ast.Frac f) {
            sb.append('(');
            linear(f.num(), sb);
            sb.append(")/(");
            linear(f.den(), sb);
            sb.append(')');
        } else if (node instanceof Ast.Sqrt s) {
            sb.append("sqrt(");
            linear(s.arg(), sb);
            sb.append(')');
        } else if (node instanceof Ast.Root r) {
            linear(r.arg(), sb);
            sb.append("^(1/");
            linear(r.index(), sb);
            sb.append(')');
        } else if (node instanceof Ast.Group g) {
            sb.append(g.open());
            linear(g.inner(), sb);
            sb.append(g.close());
        } else if (node instanceof Ast.Matrix m) {
            linearMatrix(m, sb);
        } else if (node instanceof Ast.Script s) {
            linear(s.base(), sb);
            if (s.sub() != null) {
                sb.append('_');
                linearBraced(s.sub(), sb);
            }
            if (s.sup() != null) {
                sb.append('^');
                linearBraced(s.sup(), sb);
            }
        } else if (node instanceof Ast.BigOp b) {
            sb.append(b.unicode());
            if (b.sub() != null) {
                sb.append('_');
                linearBraced(b.sub(), sb);
            }
            if (b.sup() != null) {
                sb.append('^');
                linearBraced(b.sup(), sb);
            }
        } else if (node instanceof Ast.Accent a) {
            linear(a.arg(), sb);
        }
    }

    /** Матрица в линейной записи: (a, b; c, d). */
    private static void linearMatrix(Ast.Matrix m, StringBuilder sb) {
        if (m.open() != 0) sb.append(m.open());
        for (int r = 0; r < m.rows().size(); r++) {
            if (r > 0) sb.append("; ");
            List<Ast> row = m.rows().get(r);
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) sb.append(", ");
                linear(row.get(c), sb);
            }
        }
        if (m.open() != 0) sb.append(m.close());
    }

    private static void linearBraced(Ast node, StringBuilder sb) {
        sb.append('{');
        linear(node, sb);
        sb.append('}');
    }

    private MathMlGen() {}
}
