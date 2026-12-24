package formulagen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// блок формулы, из таких блоков складывается формула на правой панели
//
// блок бывает текстовый (буквы, цифры и знаки в одном поле) или конструкция со
// слотами, то есть местами куда что-то подставляется: у дроби это числитель и
// знаменатель, у степени основание и показатель. в слоте лежит цепочка блоков,
// так что формулы вкладываются друг в друга как матрёшки
final class Block {

    // тип блока; в скобках — название, слот main (куда переходит текст поля) и подписи слотов
    enum Kind {
        TEXT("", -1),
        FRAC("Дробь", 0, "числитель", "знаменатель"),
        SQRT("Корень", 0, "выражение"),
        ROOT("Корень степени n", 1, "степень", "выражение"),
        POWER("Степень", 0, "основание", "показатель"),
        INDEX("Нижний индекс", 0, "основание", "индекс"),
        POWER_INDEX("Степень и индекс", 0, "основание", "показатель", "индекс"),
        INTEGRAL("Интеграл", 2, "от", "до", "выражение"),
        SUM("Сумма", 3, "по", "от", "до", "выражение"),
        PROD("Произведение", 3, "по", "от", "до", "выражение"),
        LIM("Предел", 0, "выражение", "переменная", "значение"),
        BRACKETS("Скобки", 0, "выражение"),
        ACCENT("Акцент", 0, "выражение"),
        FUNCTION("Функция", 2, "", "", "аргумент"),
        MATRIX("Матрица", -1),
        // производная штрихом: variant — число штрихов (1–3)
        DERIV("Производная", 0, "выражение"),
        // система уравнений и совокупность: как матрица, но скобка только слева; каждая строка — слот
        CASES("Система", -1);

        final String title;
        // слот, в который переходит текст поля при добавлении блока (-1 — не берёт текст)
        final int main;
        final String[] slots;

        Kind(String title, int main, String... slots) {
            this.title = title;
            this.main = main;
            this.slots = slots;
        }

        // интеграл, сумма, произведение или предел: их выражение — весь остаток слота
        boolean consumesRest() {
            return this == INTEGRAL || this == SUM || this == PROD || this == LIM;
        }
    }

    // слот — место подстановки: подпись и последовательность блоков
    static final class Slot {
        final String label;
        // простое поле: только текст, блоки в него не кладутся (имя функции и её основание)
        boolean plain;
        final List<Block> items = new ArrayList<>();

        Slot(String label) {
            this.label = label;
        }
    }

    // пункт ленты: группа (как в Word), подпись, LaTeX значка и создаваемый блок. У текстовых пунктов в variant — вставляемый текст
    record Template(String group, String label, String icon, Kind kind, String variant) {}

    // название группы символов на ленте
    static final String SYMBOLS = "Символы";

    // структуры ленты: группы в порядке ленты Word; первый пункт группы показан на самой плитке
    static final List<Template> TEMPLATES = List.of(
            new Template("Дробь", "Дробь", "\\frac{a}{b}", Kind.FRAC, ""),
            new Template("Индекс", "Нижний индекс", "x_{a}", Kind.INDEX, ""),
            new Template("Индекс", "Верхний индекс", "x^{a}", Kind.POWER, ""),
            new Template("Индекс", "Степень и индекс", "x_{a}^{b}", Kind.POWER_INDEX, ""),
            new Template("Индекс", "Производная (штрих)", "f^{\\prime}(x)", Kind.DERIV, "1"),
            new Template("Индекс", "Вторая производная", "f^{\\prime\\prime}(x)", Kind.DERIV, "2"),
            new Template("Индекс", "Третья производная", "f^{\\prime\\prime\\prime}(x)", Kind.DERIV, "3"),
            new Template("Корень", "Квадратный корень", "\\sqrt{x}", Kind.SQRT, ""),
            new Template("Корень", "Корень степени n", "\\sqrt[n]{x}", Kind.ROOT, ""),
            new Template("Интеграл", "Интеграл", "\\int", Kind.INTEGRAL, "\u222B"),
            new Template("Интеграл", "Двойной интеграл", "\\iint", Kind.INTEGRAL, "\u222C"),
            new Template("Интеграл", "Тройной интеграл", "\\iiint", Kind.INTEGRAL, "\u222D"),
            new Template("Интеграл", "Криволинейный интеграл", "\\oint", Kind.INTEGRAL, "\u222E"),
            new Template("Интеграл", "Поверхностный интеграл", "\\text{\u222F}", Kind.INTEGRAL, "\u222F"),
            new Template("Интеграл", "Объемный интеграл", "\\text{\u2230}", Kind.INTEGRAL, "\u2230"),
            new Template("Крупный оператор", "Сумма", "\\sum", Kind.SUM, "\u2211"),
            new Template("Крупный оператор", "Произведение", "\\prod", Kind.PROD, "\u220F"),
            new Template("Крупный оператор", "Копроизведение", "\\coprod", Kind.PROD, "\u2210"),
            new Template("Крупный оператор", "Объединение", "\\bigcup", Kind.SUM, "\u222A"),
            new Template("Крупный оператор", "Пересечение", "\\bigcap", Kind.SUM, "\u2229"),
            new Template("Скобка", "Круглые скобки", "\\left(x\\right)", Kind.BRACKETS, "()"),
            new Template("Скобка", "Квадратные скобки", "\\left[x\\right]", Kind.BRACKETS, "[]"),
            new Template("Скобка", "Фигурные скобки", "\\left\\{x\\right\\}", Kind.BRACKETS, "{}"),
            new Template("Скобка", "Модуль", "\\left|x\\right|", Kind.BRACKETS, "||"),
            new Template("Скобка", "Норма", "\\left\\|x\\right\\|", Kind.BRACKETS, "\u2016\u2016"),
            new Template("Скобка", "Пол", "\\left\\lfloor x\\right\\rfloor", Kind.BRACKETS, "\u230A\u230B"),
            new Template("Скобка", "Потолок", "\\left\\lceil x\\right\\rceil", Kind.BRACKETS, "\u2308\u2309"),
            new Template("Скобка", "Система уравнений",
                    "\\left\\{\\begin{array}{l}a = b \\\\ c = d\\end{array}\\right.", Kind.CASES, "cases 2x1"),
            new Template("Скобка", "Система из трёх уравнений",
                    "\\left\\{\\begin{array}{l}a = b \\\\ c = d \\\\ e = f\\end{array}\\right.", Kind.CASES, "cases 3x1"),
            new Template("Скобка", "Совокупность",
                    "\\left[\\begin{array}{l}a = b \\\\ c = d\\end{array}\\right.", Kind.CASES, "bcases 2x1"),
            new Template("Функция", "Синус", "\\sin\\left(x\\right)", Kind.FUNCTION, "sin"),
            new Template("Функция", "Косинус", "\\cos\\left(x\\right)", Kind.FUNCTION, "cos"),
            new Template("Функция", "Тангенс", "\\tan\\left(x\\right)", Kind.FUNCTION, "tan"),
            new Template("Функция", "Экспонента", "\\exp\\left(x\\right)", Kind.FUNCTION, "exp"),
            new Template("Функция", "Натуральный логарифм", "\\ln\\left(x\\right)", Kind.FUNCTION, "ln"),
            new Template("Функция", "Логарифм", "\\log\\left(x\\right)", Kind.FUNCTION, "log"),
            new Template("Функция", "Логарифм с основанием", "\\log_{2}\\left(x\\right)", Kind.FUNCTION, "log|2"),
            new Template("Диакритические знаки", "Черта", "\\bar{x}", Kind.ACCENT, "bar"),
            new Template("Диакритические знаки", "Вектор", "\\vec{x}", Kind.ACCENT, "vec"),
            new Template("Диакритические знаки", "Шляпка", "\\hat{x}", Kind.ACCENT, "hat"),
            new Template("Диакритические знаки", "Тильда", "\\tilde{x}", Kind.ACCENT, "tilde"),
            new Template("Диакритические знаки", "Точка", "\\dot{x}", Kind.ACCENT, "dot"),
            new Template("Диакритические знаки", "Две точки", "\\ddot{x}", Kind.ACCENT, "ddot"),
            new Template("Диакритические знаки", "Три точки", "\\dddot{x}", Kind.ACCENT, "dddot"),
            new Template("Диакритические знаки", "Ударение", "\\acute{a}", Kind.ACCENT, "acute"),
            new Template("Диакритические знаки", "Гравис", "\\grave{a}", Kind.ACCENT, "grave"),
            new Template("Диакритические знаки", "Галочка", "\\check{a}", Kind.ACCENT, "check"),
            new Template("Диакритические знаки", "Бревис", "\\breve{a}", Kind.ACCENT, "breve"),
            new Template("Предел и логарифм", "Предел", "\\lim_{x\\to a}", Kind.LIM, ""),
            new Template("Предел и логарифм", "Максимум", "\\max_{x}", Kind.LIM, "max"),
            new Template("Предел и логарифм", "Минимум", "\\min_{x}", Kind.LIM, "min"),
            new Template("Предел и логарифм", "Супремум", "\\sup_{x}", Kind.LIM, "sup"),
            new Template("Предел и логарифм", "Инфимум", "\\inf_{x}", Kind.LIM, "inf"),
            new Template("Оператор", "Плюс", "+", Kind.TEXT, "+"),
            new Template("Оператор", "Минус", "-", Kind.TEXT, "-"),
            new Template("Оператор", "Умножить ×", "\\times", Kind.TEXT, "times"),
            new Template("Оператор", "Умножить ⋅", "\\cdot", Kind.TEXT, "cdot"),
            new Template("Оператор", "Плюс-минус", "\\pm", Kind.TEXT, "pm"),
            new Template("Оператор", "Минус-плюс", "\\mp", Kind.TEXT, "mp"),
            new Template("Оператор", "Факториал", "n!", Kind.TEXT, "!"),
            new Template("Матрица", "Матрица 2×2", "\\begin{pmatrix}a & b \\\\ c & d\\end{pmatrix}",
                    Kind.MATRIX, "pmatrix 2x2"),
            new Template("Матрица", "Матрица 3×3", "\\begin{pmatrix}a & b & c \\\\ d & e & f \\\\ g & h & i\\end{pmatrix}",
                    Kind.MATRIX, "pmatrix 3x3"),
            new Template("Матрица", "Матрица 2×3", "\\begin{pmatrix}a & b & c \\\\ d & e & f\\end{pmatrix}",
                    Kind.MATRIX, "pmatrix 2x3"),
            new Template("Матрица", "Матрица 3×2", "\\begin{pmatrix}a & b \\\\ c & d \\\\ e & f\\end{pmatrix}",
                    Kind.MATRIX, "pmatrix 3x2"),
            new Template("Матрица", "Матрица в [ ]", "\\begin{bmatrix}a & b \\\\ c & d\\end{bmatrix}",
                    Kind.MATRIX, "bmatrix 2x2"),
            new Template("Матрица", "Матрица в { }", "\\begin{Bmatrix}a & b \\\\ c & d\\end{Bmatrix}",
                    Kind.MATRIX, "Bmatrix 2x2"),
            new Template("Матрица", "Определитель 2×2", "\\begin{vmatrix}a & b \\\\ c & d\\end{vmatrix}",
                    Kind.MATRIX, "vmatrix 2x2"),
            new Template("Матрица", "Определитель 3×3",
                    "\\begin{vmatrix}a & b & c \\\\ d & e & f \\\\ g & h & i\\end{vmatrix}",
                    Kind.MATRIX, "vmatrix 3x3"));

    // группы ленты по порядку
    static final List<String> GROUPS = TEMPLATES.stream().map(Template::group).distinct().toList();

    // частые символы — на ленте (сетка 2×3); подпись, LaTeX значка и вставляемый текст
    static final List<Template> SYMBOLS_ON_RIBBON = List.of(
            new Template(SYMBOLS, "плюс-минус", "\\pm", Kind.TEXT, "pm"),
            new Template(SYMBOLS, "умножить", "\\times", Kind.TEXT, "times"),
            new Template(SYMBOLS, "не равно", "\\ne", Kind.TEXT, "ne"),
            new Template(SYMBOLS, "меньше или равно", "\\le", Kind.TEXT, "le"),
            new Template(SYMBOLS, "стрелка", "\\to", Kind.TEXT, "to"),
            new Template(SYMBOLS, "бесконечность", "\\infty", Kind.TEXT, "infty"));

    // остальные символы — палитра «Ещё»: знаки, греческие буквы и функции
    static final List<Template> MORE_SYMBOLS = List.of(
            new Template("Знаки", "плюс", "+", Kind.TEXT, "+"),
            new Template("Знаки", "минус", "-", Kind.TEXT, "-"),
            new Template("Знаки", "умножить ⋅", "\\cdot", Kind.TEXT, "cdot"),
            new Template("Знаки", "равно", "=", Kind.TEXT, "="),
            new Template("Знаки", "больше или равно", "\\ge", Kind.TEXT, "ge"),
            new Template("Знаки", "тождественно равно", "\\equiv", Kind.TEXT, "equiv"),
            new Template("Знаки", "примерно равно", "\\approx", Kind.TEXT, "approx"),
            new Template("Знаки", "минус-плюс", "\\mp", Kind.TEXT, "mp"),
            new Template("Знаки", "частная производная", "\\partial", Kind.TEXT, "partial"),
            new Template("Знаки", "набла", "\\nabla", Kind.TEXT, "nabla"),
            new Template("Знаки", "принадлежит", "\\in", Kind.TEXT, "in"),
            new Template("Знаки", "не принадлежит", "\\notin", Kind.TEXT, "notin"),
            new Template("Знаки", "подмножество", "\\subset", Kind.TEXT, "subset"),
            new Template("Знаки", "объединение", "\\cup", Kind.TEXT, "cup"),
            new Template("Знаки", "пересечение", "\\cap", Kind.TEXT, "cap"),
            new Template("Знаки", "пустое множество", "\\emptyset", Kind.TEXT, "emptyset"),
            new Template("Знаки", "для всех", "\\forall", Kind.TEXT, "forall"),
            new Template("Знаки", "существует", "\\exists", Kind.TEXT, "exists"),
            new Template("Греческие буквы", "альфа", "\\alpha", Kind.TEXT, "alpha"),
            new Template("Греческие буквы", "бета", "\\beta", Kind.TEXT, "beta"),
            new Template("Греческие буквы", "гамма", "\\gamma", Kind.TEXT, "gamma"),
            new Template("Греческие буквы", "дельта", "\\delta", Kind.TEXT, "delta"),
            new Template("Греческие буквы", "эпсилон", "\\epsilon", Kind.TEXT, "epsilon"),
            new Template("Греческие буквы", "дзета", "\\zeta", Kind.TEXT, "zeta"),
            new Template("Греческие буквы", "эта", "\\eta", Kind.TEXT, "eta"),
            new Template("Греческие буквы", "тета", "\\theta", Kind.TEXT, "theta"),
            new Template("Греческие буквы", "йота", "\\iota", Kind.TEXT, "iota"),
            new Template("Греческие буквы", "каппа", "\\kappa", Kind.TEXT, "kappa"),
            new Template("Греческие буквы", "лямбда", "\\lambda", Kind.TEXT, "lambda"),
            new Template("Греческие буквы", "мю", "\\mu", Kind.TEXT, "mu"),
            new Template("Греческие буквы", "ню", "\\nu", Kind.TEXT, "nu"),
            new Template("Греческие буквы", "кси", "\\xi", Kind.TEXT, "xi"),
            new Template("Греческие буквы", "омикрон", "\\text{\u03BF}", Kind.TEXT, "omicron"),
            new Template("Греческие буквы", "пи", "\\pi", Kind.TEXT, "pi"),
            new Template("Греческие буквы", "ро", "\\rho", Kind.TEXT, "rho"),
            new Template("Греческие буквы", "сигма", "\\sigma", Kind.TEXT, "sigma"),
            new Template("Греческие буквы", "тау", "\\tau", Kind.TEXT, "tau"),
            new Template("Греческие буквы", "ипсилон", "\\upsilon", Kind.TEXT, "upsilon"),
            new Template("Греческие буквы", "фи", "\\phi", Kind.TEXT, "phi"),
            new Template("Греческие буквы", "хи", "\\chi", Kind.TEXT, "chi"),
            new Template("Греческие буквы", "пси", "\\psi", Kind.TEXT, "psi"),
            new Template("Греческие буквы", "омега", "\\omega", Kind.TEXT, "omega"),
            new Template("Греческие буквы", "гамма заглавная", "\\Gamma", Kind.TEXT, "Gamma"),
            new Template("Греческие буквы", "дельта заглавная", "\\Delta", Kind.TEXT, "Delta"),
            new Template("Греческие буквы", "тета заглавная", "\\Theta", Kind.TEXT, "Theta"),
            new Template("Греческие буквы", "лямбда заглавная", "\\Lambda", Kind.TEXT, "Lambda"),
            new Template("Греческие буквы", "сигма заглавная", "\\Sigma", Kind.TEXT, "Sigma"),
            new Template("Греческие буквы", "фи заглавная", "\\Phi", Kind.TEXT, "Phi"),
            new Template("Греческие буквы", "пси заглавная", "\\Psi", Kind.TEXT, "Psi"),
            new Template("Греческие буквы", "омега заглавная", "\\text{\u03A9}", Kind.TEXT, "Omega"),
            new Template("Функции", "котангенс", "\\cot", Kind.TEXT, "cot"),
            new Template("Функции", "арккосинус", "\\arccos", Kind.TEXT, "arccos"),
            new Template("Функции", "арксинус", "\\arcsin", Kind.TEXT, "arcsin"),
            new Template("Функции", "арктангенс", "\\arctan", Kind.TEXT, "arctan"),
            new Template("Функции", "гиперболический синус", "\\sinh", Kind.TEXT, "sinh"),
            new Template("Функции", "гиперболический косинус", "\\cosh", Kind.TEXT, "cosh"),
            new Template("Функции", "гиперболический тангенс", "\\tanh", Kind.TEXT, "tanh"),
            new Template("Функции", "десятичный логарифм", "\\lg", Kind.TEXT, "lg"),
            new Template("Функции", "минимум", "\\min", Kind.TEXT, "min"),
            new Template("Функции", "максимум", "\\max", Kind.TEXT, "max"),
            new Template("Функции", "определитель", "\\det", Kind.TEXT, "det"));

    // названия акцентов в шапке блока по виду
    private static final Map<String, String> ACCENT_TITLES = Map.ofEntries(
            Map.entry("bar", "Черта сверху"), Map.entry("vec", "Вектор"), Map.entry("hat", "Шляпка"),
            Map.entry("tilde", "Тильда"), Map.entry("dot", "Точка"), Map.entry("ddot", "Две точки"),
            Map.entry("dddot", "Три точки"), Map.entry("acute", "Ударение"), Map.entry("grave", "Гравис"),
            Map.entry("check", "Галочка"), Map.entry("breve", "Бревис"));

    // пункт ленты по подписи
    static Template template(String label) {
        return TEMPLATES.stream().filter(t -> t.label().equals(label)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Нет пункта ленты «" + label + "»"));
    }

    final Kind kind;
    // текстовый блок: буквы, цифры и знаки в компактном синтаксисе
    String text = "";
    // знак большого оператора, вид акцента или пара скобок ("()", "[]", "{}", "||");
    // у функции — имя и через «|» основание ("sin", "log|2"); у матрицы — вид
    // скобок с размером ("pmatrix 2x2"); у предела — операция ("", "max", …)
    final String variant;
    // скобки: открывающая и закрывающая
    final char open;
    final char close;
    // размер матрицы (у остальных блоков 0)
    final int rows;
    final int cols;
    // слоты с содержимым (у текстового блока пусто); у матрицы каждая клетка — слот
    final List<Slot> slots = new ArrayList<>();

    private Block(Kind kind, String variant) {
        this.kind = kind;
        this.variant = variant;
        String brackets = switch (kind) {
            case BRACKETS -> variant;
            case MATRIX -> switch (matrixEnv()) {
                case "pmatrix" -> "()";
                case "bmatrix" -> "[]";
                case "Bmatrix" -> "{}";
                case "vmatrix" -> "||";
                default -> "";
            };
            case CASES -> "cases".equals(matrixEnv()) ? "{" : "["; // закрывающей нет
            default -> "";
        };
        this.open = brackets.isEmpty() ? 0 : brackets.charAt(0);
        this.close = brackets.length() > 1 ? brackets.charAt(1) : 0;
        int r = 0;
        int c = 0;
        if (kind == Kind.MATRIX || kind == Kind.CASES) {
            String[] size = variant.substring(matrixEnv().length()).trim().split("[^0-9]+");
            r = Integer.parseInt(size[0]);
            c = Integer.parseInt(size[1]);
            for (int i = 0; i < r * c; i++) {
                Slot cell = new Slot("");
                cell.items.add(text(""));
                slots.add(cell);
            }
        } else {
            for (String label : kind.slots) {
                Slot slot = new Slot(label);
                slot.plain = kind == Kind.FUNCTION && label.isEmpty();
                slot.items.add(text("")); // в пустом слоте уже есть поле
                slots.add(slot);
            }
            if (kind == Kind.FUNCTION) {
                String[] parts = variant.split("\\|", -1);
                slots.get(0).items.set(0, text(parts[0]));
                slots.get(1).items.set(0, text(parts.length > 1 ? parts[1] : ""));
            }
        }
        this.rows = r;
        this.cols = c;
    }

    // текстовый блок
    static Block text(String text) {
        Block b = new Block(Kind.TEXT, "");
        b.text = text == null ? "" : text;
        return b;
    }

    // пустой блок конструкции
    static Block construct(Kind kind, String variant) {
        if (kind == Kind.TEXT) throw new IllegalArgumentException("Текстовый блок создаётся через text(…)");
        return new Block(kind, variant);
    }

    // матрица rows×cols; env — имя в записи (pmatrix, bmatrix, Bmatrix, vmatrix, matrix).
    // cases и bcases — те же клетки, но скобка только слева: система уравнений и совокупность
    static Block matrix(int rows, int cols, String env) {
        return construct(env.endsWith("cases") ? Kind.CASES : Kind.MATRIX, env + " " + rows + "x" + cols);
    }

    // имя окружения матрицы в записи: pmatrix, bmatrix … (вид скобок матрицы)
    String matrixEnv() {
        return variant.trim().split("\\s+")[0];
    }

    // выражение большого оператора — слот, в который уходит остаток строки (у предела он первый, у остальных — последний)
    Block.Slot expression() {
        return slots.get(kind == Kind.LIM ? 0 : slots.size() - 1);
    }

    // название блока в шапке
    String title() {
        return switch (kind) {
            case INTEGRAL -> switch (variant) {
                case "\u222C" -> "Двойной интеграл";
                case "\u222D" -> "Тройной интеграл";
                case "\u222E" -> "Криволинейный интеграл";
                case "\u222F" -> "Поверхностный интеграл";
                case "\u2230" -> "Объемный интеграл";
                default -> kind.title;
            };
            case SUM, PROD -> switch (variant) {
                case "\u2210" -> "Копроизведение";
                case "\u222A" -> "Объединение";
                case "\u2229" -> "Пересечение";
                default -> kind.title;
            };
            case LIM -> switch (variant) {
                case "max" -> "Максимум";
                case "min" -> "Минимум";
                case "sup" -> "Супремум";
                case "inf" -> "Инфимум";
                default -> kind.title;
            };
            case BRACKETS -> switch (variant) {
                case "[]" -> "Квадратные скобки";
                case "{}" -> "Фигурные скобки";
                case "||" -> "Модуль";
                case "\u2016\u2016" -> "Норма";
                case "\u230A\u230B" -> "Пол";
                case "\u2308\u2309" -> "Потолок";
                default -> kind.title;
            };
            case ACCENT -> ACCENT_TITLES.getOrDefault(variant, kind.title);
            case FUNCTION -> switch (variant.split("\\|")[0]) {
                case "sin" -> "Синус";
                case "cos" -> "Косинус";
                case "tan" -> "Тангенс";
                case "exp" -> "Экспонента";
                case "ln" -> "Логарифм ln";
                case "log" -> "Логарифм log";
                default -> "Функция " + variant.split("\\|")[0];
            };
            case MATRIX -> (open == '|' ? "Определитель" : "Матрица") + " " + rows + "×" + cols;
            case CASES -> (open == '{' ? "Система" : "Совокупность") + " " + rows + "×" + cols;
            case DERIV -> switch (variant) {
                case "2" -> "Вторая производная";
                case "3" -> "Третья производная";
                default -> kind.title;
            };
            default -> kind.title;
        };
    }

    // пункт ленты → новый блок
    static Block from(Template template) {
        return template.kind() == Kind.TEXT ? text(template.variant()) : construct(template.kind(), template.variant());
    }

    // приводит содержимое слота к виду «текст, блок, текст, …, текст»: у каждого
    // блока есть поле до и после него, а соседние тексты склеиваются
    static void normalize(Slot slot) {
        List<Block> normalized = normalized(slot.items);
        slot.items.clear();
        slot.items.addAll(normalized);
    }

    // то же для списка блоков
    static List<Block> normalized(List<Block> items) {
        return alternate(merge(new ArrayList<>(items)));
    }

    private static List<Block> merge(List<Block> items) {
        List<Block> out = new ArrayList<>();
        for (Block b : items) {
            Block last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (b.kind == Kind.TEXT && last != null && last.kind == Kind.TEXT) {
                last.text = joinText(last.text, b.text);
            } else {
                out.add(b);
            }
        }
        return out;
    }

    private static String joinText(String a, String b) {
        if (a.isBlank()) return b;
        if (b.isBlank()) return a;
        return a + " " + b;
    }

    private static List<Block> alternate(List<Block> items) {
        List<Block> out = new ArrayList<>();
        for (Block b : items) {
            boolean afterText = !out.isEmpty() && out.get(out.size() - 1).kind == Kind.TEXT;
            if (b.kind != Kind.TEXT && !afterText) out.add(text(""));
            out.add(b);
        }
        if (out.isEmpty() || out.get(out.size() - 1).kind != Kind.TEXT) out.add(text(""));
        return out;
    }
}
