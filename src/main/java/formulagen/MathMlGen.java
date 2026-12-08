package formulagen;

/**
/**
 * Генератор Presentation MathML из AST формулы.
 *
 * Выдаёт <math xmlns="http://www.w3.org/1998/Math/MathML">…</math> — тот же
 * вид входа, на котором проверен офисный конвертер MML2OMML.XSL.
 */
public final class MathMlGen {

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
        if (node instanceof Ast.Ident id) return tag("mi", esc(id.unicode()));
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
        if (node instanceof Ast.Group g) {
            return tag("mo", fence(g.open())) + gen(g.inner()) + tag("mo", fence(g.close()));
        }
        if (node instanceof Ast.Script s) return genScript(s);
        if (node instanceof Ast.BigOp b) return genBigOp(b);
        if (node instanceof Ast.Accent a) return genAccent(a);
        throw new IllegalStateException("Неизвестный узел AST: " + node.getClass());
    }

    private static String genRow(Ast.Row row) {
        StringBuilder sb = new StringBuilder();
        if (row.items().isEmpty()) return "";
        if (row.items().size() == 1) return gen(row.items().get(0));
        sb.append("<mrow>");
        for (Ast item : row.items()) sb.append(gen(item));
        sb.append("</mrow>");
        return sb.toString();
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
        String op;
        if (b.under()) {
            // lim: предел снизу
            op = "<munder>" + tag("mo", "lim") + genOrEmpty(b.sub()) + "</munder>";
            return b.sub() == null ? tag("mo", "lim") : op;
        }
        String sign = tag("mo", esc(b.unicode()));
        if (b.sub() != null && b.sup() != null) {
            return "<msubsup>" + sign + gen(b.sub()) + gen(b.sup()) + "</msubsup>";
        }
        if (b.sub() != null) return "<msub>" + sign + gen(b.sub()) + "</msub>";
        if (b.sup() != null) return "<msup>" + sign + gen(b.sup()) + "</msup>";
        return sign;
    }

    private static String genAccent(Ast.Accent a) {
        return switch (a.kind()) {
            case "bar" -> "<mover accent=\"true\">" + gen(a.arg()) + tag("mo", "\u00AF") + "</mover>";
            case "hat" -> "<mover accent=\"true\">" + gen(a.arg()) + tag("mo", "\u005E") + "</mover>";
            case "tilde" -> "<mover accent=\"true\">" + gen(a.arg()) + tag("mo", "\u007E") + "</mover>";
            case "vec" -> "<mover accent=\"true\">" + gen(a.arg()) + tag("mo", "\u2192") + "</mover>";
            default -> throw new IllegalStateException("Неизвестный акцент: " + a.kind());
        };
    }

    /** Вертикальная черта как обычный символ (| для abs). */
    private static String fence(char c) {
        return String.valueOf(c);
    }

    private static String genOrEmpty(Ast node) {
        return node == null ? "" : gen(node);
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
            sb.append(b.under() ? "lim" : b.unicode());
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

    private static void linearBraced(Ast node, StringBuilder sb) {
        sb.append('{');
        linear(node, sb);
        sb.append('}');
    }

    private MathMlGen() {}
}
