package formulagen;

import formulagen.Lexer.Kind;
import formulagen.Lexer.Token;

import java.util.ArrayList;
import java.util.List;

// рекурсивный нисходящий парсер: список токенов -> дерево формулы
//
// грамматика:
// row   := item*
// item  := atom (('^' arg) | ('_' arg))*
// arg   := '{' row '}' | atom-simple
// atom  := NUM | NAME | OPER | '(' row ')' | '[' row ']'
//        | frac{row}{row} | sqrt{row} | root{row}{row} | abs{row}
//        | norm/floor/ceil{row} | bar/vec/hat/tilde/dot/ddot/dddot/acute/grave/check/breve{row}
//        | matrix/pmatrix/bmatrix/Bmatrix/vmatrix{клетки, …; …}
//        | cases/bcases{строка; …}   (система уравнений и совокупность — одна скобка слева)
// после элемента могут стоять штрихи производной: f', f'' — это верхний индекс из знаков ′
final class Parser {

    private final List<Token> tokens;
    private int pos;

    private Parser(List<Token> tokens) {
        this.tokens = tokens;
    }

    // разбирает строку описания в AST. бросает FormulaException
    static Ast.Row parse(String src) {
        Parser p = new Parser(Lexer.tokenize(src));
        Ast.Row row = p.parseRow(null);
        if (p.pos < p.tokens.size()) {
            Token t = p.peek();
            throw new FormulaException("Лишняя закрывающая скобка «" + t.text() + "» на позиции " + t.pos());
        }
        return row;
    }

    // --- вспомогательные ---

    private Token peek() {
        return pos < tokens.size() ? tokens.get(pos) : null;
    }

    private Token next() {
        Token t = peek();
        if (t == null) throw new FormulaException("Неожиданный конец описания формулы");
        pos++;
        return t;
    }

    // --- грамматика ---

    // разбирает последовательность до конца ввода или закрывающей скобки stop (в клетках матрицы — ещё до запятой и точки с запятой)
    private Ast.Row parseRow(Kind stop) {
        return parseRow(stop, false);
    }

    private Ast.Row parseRow(Kind stop, boolean cells) {
        List<Ast> items = new ArrayList<>();
        while (true) {
            Token t = peek();
            if (t == null || t.kind() == stop) break;
            if (cells && t.kind() == Kind.OPER && (t.text().equals(",") || t.text().equals(";"))) break;
            items.add(parseItem());
        }
        return new Ast.Row(items);
    }

    private Ast parseItem() {
        Ast base = parseAtom();
        // индексы: ^ и _ в любом порядке, в том числе оба сразу
        Ast sub = null;
        // штрих производной: f', f''
        Ast sup = primes();
        while (true) {
            Token t = peek();
            if (t == null) break;
            if (t.kind() == Kind.CARET && sup == null) {
                pos++;
                sup = parseArg();
            } else if (t.kind() == Kind.UNDERSCORE && sub == null) {
                pos++;
                sub = parseArg();
            } else {
                break;
            }
        }
        Ast node;
        if (sub == null && sup == null) {
            node = base;
        } else if (sup == null && underOp(base)) {
            // lim, max, min, sup, inf: условие идёт ПОД знаком; пустое условие — его нет
            node = new Ast.BigOp(underName(base), Ast.isBlank(sub) ? null : sub, null, true);
        } else {
            node = new Ast.Script(base, sub, sup);
        }
        // штрихи после степени или индекса тоже относятся ко всему выражению: x^2' это (x²)′
        Ast more = primes();
        // с индексом штрих идёт в тот же узел: x_1' → x с индексом 1 и штрихом
        if (more != null) node = sup == null ? new Ast.Script(base, sub, more) : new Ast.Script(node, null, more);
        // дробь через слэш: числитель — уже разобранное, знаменатель — следующий элемент
        Token t = peek();
        if (t != null && t.kind() == Kind.OPER && t.text().equals("/")) {
            pos++;
            Ast den = parseItem();
            return new Ast.Frac(node, den);
        }
        return node;
    }

    // штрихи производной сразу после основания: один знак или строка из нескольких
    private Ast primes() {
        int count = 0;
        while (peek() != null && peek().kind() == Kind.OPER && "\u2032".equals(peek().text())) {
            pos++;
            count++;
        }
        return count == 0 ? null : Ast.primeMarks(count);
    }

    // аргумент индекса: {последовательность} или один простой элемент
    private Ast parseArg() {
        Token t = peek();
        if (t == null) throw new FormulaException("После ^ или _ ожидается аргумент");
        if (t.kind() == Kind.LBRACE) {
            pos++;
            Ast.Row inner = parseRow(Kind.RBRACE);
            next(); // съедаем }
            return inner;
        }
        // одиночный элемент без скобок: число, буква, имя
        if (t.kind() == Kind.NUM) { pos++; return new Ast.Num(t.text()); }
        if (t.kind() == Kind.NAME) { pos++; return nameToNode(t); }
        if (t.kind() == Kind.OPER) { pos++; return new Ast.Oper(t.text()); }
        throw new FormulaException("После ^ или _ ожидается {…} или один символ, найдено «" + t.text() + "»");
    }

    private Ast parseAtom() {
        Token t = peek();
        if (t == null) throw new FormulaException("Неожиданный конец описания формулы");

        switch (t.kind()) {
            case NUM -> { pos++; return new Ast.Num(t.text()); }
            case OPER -> { pos++; return new Ast.Oper(t.text()); }
            case LPAREN -> { pos++; return group('(', Kind.RPAREN, ')'); }
            case LBRACK -> { pos++; return group('[', Kind.RBRACK, ']'); }
            case LBRACE -> { pos++; return group('{', Kind.RBRACE, '}'); }
            case RPAREN, RBRACK, RBRACE -> throw new FormulaException(
                    "Лишняя закрывающая скобка «" + t.text() + "» на позиции " + t.pos());
            case CARET, UNDERSCORE -> throw new FormulaException(
                    "«" + t.text() + "» без основания: индекс должен идти после выражения, позиция " + t.pos());
            case NAME -> {
                pos++;
                Ast node = nameToNode(t);
                // производная функции: штрих относится к имени, а не к вызову — f'(x) это (f′)(x)
                Ast sup = primes();
                if (sup != null) node = new Ast.Script(node, null, sup);
                // вызов функции: sin(x) — скобки приклеиваются к имени
                if (node instanceof Ast.Func && peek() != null
                        && peek().kind() == Kind.LPAREN) {
                    Ast args = parseAtom();
                    return new Ast.Row(java.util.List.of(node, args));
                }
                return node;
            }
            default -> throw new FormulaException("Неожиданный токен «" + t.text() + "»");
        }
    }

    // скобочная группа с сохранением вида скобок
    private Ast.Group group(char open, Kind stopKind, char close) {
        Ast.Row inner = parseRow(stopKind);
        Token end = peek();
        if (end == null || end.kind() != stopKind) {
            throw new FormulaException("Не закрыта скобка «" + open + "»");
        }
        pos++;
        return new Ast.Group(open, inner, close);
    }

    // операция с условием снизу: уже lim/max/min/sup/inf либо имя функции из того же списка, после которого стоит нижний индекс
    private static boolean underOp(Ast base) {
        return base instanceof Ast.BigOp big ? big.under()
                : base instanceof Ast.Func f && Lexer.UNDER_OPS.contains(f.name());
    }

    private static String underName(Ast base) {
        return base instanceof Ast.BigOp big ? big.unicode() : ((Ast.Func) base).name();
    }

    // превращает NAME-токен в узел: конструкция, функция, большая операция или переменная
    private Ast nameToNode(Token t) {
        String name = t.text();
        switch (name) {
            case "frac" -> {
                return new Ast.Frac(bracedArg("frac"), bracedArg("frac"));
            }
            case "sqrt" -> {
                return new Ast.Sqrt(bracedArg("sqrt"));
            }
            case "root" -> {
                Ast index = bracedArg("root");
                Ast arg = bracedArg("root");
                return new Ast.Root(index, arg);
            }
            case "abs" -> {
                return new Ast.Group('|', bracedArg("abs"), '|');
            }
            case "norm" -> {
                return new Ast.Group('\u2016', bracedArg("norm"), '\u2016');   // ‖x‖
            }
            case "floor" -> {
                return new Ast.Group('\u230A', bracedArg("floor"), '\u230B');  // ⌊x⌋
            }
            case "ceil" -> {
                return new Ast.Group('\u2308', bracedArg("ceil"), '\u2309');   // ⌈x⌉
            }
            case "bar", "vec", "hat", "tilde", "dot", "ddot", "dddot",
                 "acute", "grave", "check", "breve" -> {
                return new Ast.Accent(name, bracedArg(name));
            }
            case "lim" -> {
                // lim сам разберёт нижний индекс в parseItem
                return new Ast.BigOp("lim", null, null, true);
            }
            case "matrix", "pmatrix", "bmatrix", "Bmatrix", "vmatrix", "cases", "bcases" -> {
                return matrix(name);
            }
            default -> {
                String sym = Lexer.BIGOPS.get(name);
                if (sym != null) return new Ast.BigOp(sym, null, null, false);
                String greek = Lexer.GREEK.get(name);
                if (greek != null) return new Ast.Ident(name, greek);
                String fn = Lexer.FUNCS.get(name);
                if (fn != null) return new Ast.Func(fn);
                String symbol = Lexer.SYMBOLS.get(name);
                if (symbol != null) {
                    // символы-отношения и стрелки — операторы, остальное — переменные
                    return new Ast.Oper(symbol);
                }
                return new Ast.Ident(name, name);
            }
        }
    }

    // обязательный аргумент в фигурных скобках: frac{…}{…}, sqrt{…}
    private Ast bracedArg(String what) {
        Token t = peek();
        if (t == null || t.kind() != Kind.LBRACE) {
            throw new FormulaException("После «" + what + "» ожидается {…} с аргументом");
        }
        pos++;
        Ast.Row inner = parseRow(Kind.RBRACE);
        next(); // съедаем }
        return inner;
    }

    // матрица: pmatrix{a, b; c, d} — запятая разделяет клетки строки,
    // точка с запятой — строки; имя задаёт скобки. cases{a = b; c = d} — система
    // уравнений (одна фигурная скобка слева), bcases — совокупность (квадратная)
    private Ast.Matrix matrix(String name) {
        char open;
        char close;
        switch (name) {
            case "pmatrix" -> { open = '('; close = ')'; }
            case "bmatrix" -> { open = '['; close = ']'; }
            case "Bmatrix" -> { open = '{'; close = '}'; }
            case "vmatrix" -> { open = '|'; close = '|'; }
            case "cases" -> { open = '{'; close = 0; }
            case "bcases" -> { open = '['; close = 0; }
            default -> { open = 0; close = 0; }
        }
        Token t = peek();
        if (t == null || t.kind() != Kind.LBRACE) {
            throw new FormulaException("После «" + name + "» ожидается {…} с клетками матрицы");
        }
        pos++;
        List<List<Ast>> rows = new ArrayList<>();
        List<Ast> row = new ArrayList<>();
        while (true) {
            row.add(parseRow(Kind.RBRACE, true));
            Token sep = next();
            if (sep.kind() == Kind.RBRACE) break;
            if (sep.text().equals(";")) {
                rows.add(row);
                row = new ArrayList<>();
            }
        }
        rows.add(row);
        return Ast.matrix(rows, open, close);
    }
}
