package formulagen;

import java.util.List;
import java.util.Map;

// дерево формулы -> Presentation MathML, оно идёт в Word (через буфер или файл)
//
// запись сделана так чтоб Word собирал из неё свои родные объекты уравнения:
// скобка это mfenced, функция это имя + знак применения + аргумент, у больших
// операторов пределы в msub/msup, условие снизу в munder, матрица в mtable.
// пустое поле это пустой <mrow/>, Word рисует на его месте рамку-заглушку.
// отсюда же берётся линейная запись формулы для буфера обмена
public final class MathMlGen {

    // невидимый знак «применение функции»: по нему Word собирает объект «Функция»
    private static final String FUNC_APPLY = "\u2061";

    // значок над выражением для каждого акцента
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

    // полный документ MathML для строки формулы
    public static String toMathMl(Ast.Row row) {
        return "<math xmlns=\"http://www.w3.org/1998/Math/MathML\">" + gen(row) + "</math>";
    }

    // разбор текстового описания + генерация MathML одним вызовом
    public static String fromDescription(String description) {
        return toMathMl(Parser.parse(description));
    }

    private static String gen(Ast node) {
        return switch (node) {
            case Ast.Row r -> genRow(r);
            case Ast.Num n -> tag("mn", esc(n.text()));
            case Ast.Ident id -> tag("mi", esc(id.unicode()));
            case Ast.Func f -> "<mi mathvariant=\"normal\">" + esc(f.name()) + "</mi>";
            case Ast.Oper op -> tag("mo", esc(op.unicode()));
            case Ast.Frac f -> "<mfrac>" + gen(f.num()) + gen(f.den()) + "</mfrac>";
            case Ast.Sqrt s -> "<msqrt>" + gen(s.arg()) + "</msqrt>";
            case Ast.Root r -> "<mroot>" + gen(r.arg()) + gen(r.index()) + "</mroot>";
            case Ast.Group g -> fenced(g.open(), g.inner(), g.close());
            case Ast.Matrix m -> genMatrix(m);
            case Ast.Script s -> scripts(gen(s.base()), s.sub(), s.sup());
            case Ast.BigOp b -> genBigOp(b);
            case Ast.Accent a -> "<mover accent=\"true\">" + gen(a.arg()) + tag("mo", mark(a.kind())) + "</mover>";
        };
    }

    // строка элементов; пустая строка — пустой <mrow/> (пустое поле-заполнитель)
    private static String genRow(Ast.Row row) {
        List<Ast> items = row.items();
        if (items.isEmpty()) return "<mrow/>";
        boolean wrap = items.size() > 1;
        StringBuilder sb = new StringBuilder(wrap ? "<mrow>" : "");
        for (int i = 0; i < items.size(); i++) {
            // за интегралом, суммой и произведением остаток строки — одно целое: Word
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

    // интеграл, сумма, произведение (может быть с пределами): у них в Word есть тело
    private static boolean nary(Ast node) {
        Ast base = node instanceof Ast.Script s ? s.base() : node;
        return base instanceof Ast.BigOp b && !b.under();
    }

    // имя функции (может быть с индексом: log₂) и сразу за ним аргумент в круглых скобках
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

    // знак с нижним и верхним индексом (или с одним из них)
    private static String scripts(String base, Ast sub, Ast sup) {
        if (sub != null && sup != null) return "<msubsup>" + base + gen(sub) + gen(sup) + "</msubsup>";
        if (sub != null) return "<msub>" + base + gen(sub) + "</msub>";
        return sup == null ? base : "<msup>" + base + gen(sup) + "</msup>";
    }

    private static String genBigOp(Ast.BigOp b) {
        String sign = tag("mo", esc(b.unicode()));
        // lim, max, min, sup, inf: условие снизу — «Предел снизу» Word
        if (b.under()) return b.sub() == null ? sign : "<munder>" + sign + gen(b.sub()) + "</munder>";
        return scripts(sign, b.sub(), b.sup());
    }

    private static String mark(String kind) {
        String mark = ACCENTS.get(kind);
        if (mark == null) throw new IllegalStateException("Неизвестный акцент: " + kind);
        return mark;
    }

    // выражение в паре скобок: Word собирает из него объект «Скобка» с полем внутри
    private static String fenced(char open, Ast inner, char close) {
        return "<mfenced open=\"" + esc(String.valueOf(open)) + "\" close=\""
                + esc(String.valueOf(close)) + "\">" + gen(inner) + "</mfenced>";
    }

    // матрица: таблица клеток в тех же скобках (без скобок — открытый 0)
    private static String genMatrix(Ast.Matrix m) {
        StringBuilder sb = new StringBuilder("<mrow>");
        if (m.open() != 0) {
            // у системы закрывающей скобки нет: close == 0. в записи вместо пустого значения
            // стоит пробел — пустое close Word превращает в лишний текст «true» после системы
            String close = m.close() == 0 ? " " : esc(String.valueOf(m.close()));
            sb.append("<mfenced open=\"").append(esc(String.valueOf(m.open())))
                    .append("\" close=\"").append(close).append("\">");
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

    // линейная (плоская) запись формулы для текстового буфера обмена
    public static String toLinear(Ast.Row row) {
        StringBuilder sb = new StringBuilder();
        linear(row, sb);
        return sb.toString();
    }

    private static void linear(Ast node, StringBuilder sb) {
        switch (node) {
            case Ast.Row r -> { for (Ast item : r.items()) linear(item, sb); }
            case Ast.Num n -> sb.append(n.text());
            case Ast.Ident id -> sb.append(id.unicode());
            case Ast.Func f -> sb.append(f.name());
            case Ast.Oper op -> sb.append(op.unicode());
            case Ast.Frac f -> { sb.append('('); linear(f.num(), sb); sb.append(")/("); linear(f.den(), sb); sb.append(')'); }
            case Ast.Sqrt s -> { sb.append("sqrt("); linear(s.arg(), sb); sb.append(')'); }
            case Ast.Root r -> { linear(r.arg(), sb); sb.append("^(1/"); linear(r.index(), sb); sb.append(')'); }
            case Ast.Group g -> { sb.append(g.open()); linear(g.inner(), sb); sb.append(g.close()); }
            case Ast.Matrix m -> sb.append(linearMatrix(m));
            case Ast.Script s -> { linear(s.base(), sb); linearScripts(s.sub(), s.sup(), sb); }
            case Ast.BigOp b -> { sb.append(b.unicode()); linearScripts(b.sub(), b.sup(), sb); }
            case Ast.Accent a -> linear(a.arg(), sb);
        }
    }

    // нижний и верхний индекс: _{…}^{…}
    private static void linearScripts(Ast sub, Ast sup, StringBuilder sb) {
        if (sub != null) {
            sb.append('_');
            linearBraced(sub, sb);
        }
        if (sup != null) {
            sb.append('^');
            linearBraced(sup, sb);
        }
    }

    // матрица в линейной записи: (a, b; c, d)
    private static String linearMatrix(Ast.Matrix m) {
        String body = Ast.grid(m, "; ", ", ", cell -> {
            StringBuilder sb = new StringBuilder();
            linear(cell, sb);
            return sb.toString();
        });
        return (m.open() == 0 ? "" : "" + m.open()) + body + (m.close() == 0 ? "" : "" + m.close());
    }

    private static void linearBraced(Ast node, StringBuilder sb) {
        sb.append('{');
        linear(node, sb);
        sb.append('}');
    }

    private MathMlGen() {}
}
