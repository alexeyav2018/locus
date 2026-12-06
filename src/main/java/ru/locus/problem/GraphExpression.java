package ru.locus.problem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;

/**
 * Формула графика в школьной записи (figure-graph, ADR-0073, п. 4):
 * {@code + - * / ^}, скобки, {@code |…|}, умножение без знака
 * ({@code 2x}, {@code 2(x+1)}, {@code pi(x-2)}, {@code 2 pi t}),
 * константы {@code pi} и {@code e}, закрытый перечень функций.
 *
 * <p>Разбор — рекурсивным спуском:
 * <pre>
 * сумма   := произв (('+'|'-') произв)*
 * произв  := унарный (('*'|'/') унарный | степень)*   — второе: умножение без знака
 * унарный := ('-'|'+') унарный | степень
 * степень := атом ('^' унарный)?                      — правоассоциативна
 * атом    := число | имя | функция '(' аргументы ')' | '(' сумма ')' | '|' сумма '|'
 * </pre>
 * {@code -x^2} — это {@code -(x^2)}, как в школе. Имя перед скобкой —
 * вызов, только если это функция перечня; иначе скобка — умножение.
 *
 * <p>Вне области определения значение — {@code NaN} (или бесконечность
 * при делении на ноль), а не отказ: кривая там просто не рисуется.
 * Неразбираемая запись — {@link IllegalArgumentException} с причиной
 * по-русски без номера строки: его добавляет разбор блока.
 */
final class GraphExpression {

    private static final Map<String, Double> CONSTANTS = Map.of("pi", Math.PI, "e", Math.E);

    private static final Map<String, DoubleUnaryOperator> FUNCTIONS = Map.ofEntries(
            Map.entry("sqrt", Math::sqrt),
            Map.entry("abs", Math::abs),
            Map.entry("exp", Math::exp),
            Map.entry("ln", Math::log),
            Map.entry("lg", Math::log10),
            Map.entry("sin", Math::sin),
            Map.entry("cos", Math::cos),
            Map.entry("tg", Math::tan),
            Map.entry("tan", Math::tan),
            Map.entry("ctg", value -> 1 / Math.tan(value)),
            Map.entry("cot", value -> 1 / Math.tan(value)),
            Map.entry("arcsin", Math::asin),
            Map.entry("arccos", Math::acos),
            Map.entry("arctg", Math::atan),
            Map.entry("arctan", Math::atan));

    /** Логарифм с основанием — единственная функция двух аргументов: {@code log(основание, x)}. */
    private static final String LOG = "log";

    private final DoubleUnaryOperator value;
    private final boolean variable;

    private GraphExpression(DoubleUnaryOperator value, boolean variable) {
        this.value = value;
        this.variable = variable;
    }

    /**
     * Разбирает формулу.
     *
     * @param text запись формулы
     * @param variable имя переменной, которое допускается в записи, или {@code null} — число без переменной
     * @throws IllegalArgumentException запись не разбирается; сообщение — причина
     */
    static GraphExpression parse(String text, String variable) {
        Parser parser = new Parser(tokens(text), variable);
        DoubleUnaryOperator parsed = parser.whole();
        return new GraphExpression(parsed, parser.usedVariable);
    }

    /**
     * Число в записи формулы без переменной ({@code 1/6}, {@code pi/2}, {@code -0.5}).
     *
     * @throws IllegalArgumentException запись не разбирается или не даёт числа
     */
    static double number(String text) {
        double number = parse(text, null).at(0);
        if (!Double.isFinite(number)) {
            throw new IllegalArgumentException("«" + text.strip() + "» не даёт числа");
        }
        return number;
    }

    /** Значение формулы при значении переменной. */
    double at(double argument) {
        return value.applyAsDouble(argument);
    }

    /** Есть ли в записи переменная. */
    boolean usesVariable() {
        return variable;
    }

    private enum Kind { NUMBER, NAME, SYMBOL }

    private record Token(Kind kind, String text, double number) {

        boolean is(String symbol) {
            return kind == Kind.SYMBOL && text.equals(symbol);
        }

        /**
         * Может ли с этой лексемы начаться множитель умножения без знака.
         * Черта модуля открывает множитель ({@code 2|x|}), только когда
         * разбор не внутри модуля: там она закрывает его.
         */
        boolean startsOperand(boolean insideModulus) {
            return kind == Kind.NUMBER || kind == Kind.NAME || is("(") || is("|") && !insideModulus;
        }
    }

    private static List<Token> tokens(String text) {
        List<Token> tokens = new ArrayList<>();
        int at = 0;
        while (at < text.length()) {
            char c = text.charAt(at);
            if (Character.isWhitespace(c)) {
                at++;
            } else if (Character.isDigit(c) || c == '.') {
                int end = at;
                while (end < text.length() && Character.isDigit(text.charAt(end))) {
                    end++;
                }
                if (end < text.length() && text.charAt(end) == '.') {
                    end++;
                    while (end < text.length() && Character.isDigit(text.charAt(end))) {
                        end++;
                    }
                }
                String number = text.substring(at, end);
                if (number.equals(".")) {
                    throw new IllegalArgumentException("точка без цифр");
                }
                tokens.add(new Token(Kind.NUMBER, number, Double.parseDouble(number)));
                at = end;
            } else if (isLatin(c)) {
                int end = at;
                while (end < text.length() && isLatin(text.charAt(end))) {
                    end++;
                }
                tokens.add(new Token(Kind.NAME, text.substring(at, end).toLowerCase(Locale.ROOT), 0));
                at = end;
            } else if (c == 'π') {
                tokens.add(new Token(Kind.NAME, "pi", 0));
                at++;
            } else {
                String symbol = switch (c) {
                    case '+', '-', '*', '/', '^', '(', ')', ',', '|' -> String.valueOf(c);
                    case '−', '–' -> "-";
                    case '·', '×' -> "*";
                    case ':' -> "/";
                    default -> throw new IllegalArgumentException("непонятный знак «" + c + "» в формуле");
                };
                tokens.add(new Token(Kind.SYMBOL, symbol, 0));
                at++;
            }
        }
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("пустая формула");
        }
        return tokens;
    }

    private static boolean isLatin(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static final class Parser {

        private final List<Token> tokens;
        private final String variable;
        private int at;
        private int modulusDepth;
        boolean usedVariable;

        Parser(List<Token> tokens, String variable) {
            this.tokens = tokens;
            this.variable = variable;
        }

        DoubleUnaryOperator whole() {
            DoubleUnaryOperator sum = sum();
            if (at < tokens.size()) {
                Token extra = tokens.get(at);
                if (extra.is(")")) {
                    throw new IllegalArgumentException("лишняя закрывающая скобка");
                }
                throw new IllegalArgumentException("неожиданное «" + extra.text() + "» в формуле");
            }
            return sum;
        }

        private Token peek() {
            return at < tokens.size() ? tokens.get(at) : null;
        }

        private boolean accept(String symbol) {
            Token next = peek();
            if (next != null && next.is(symbol)) {
                at++;
                return true;
            }
            return false;
        }

        private DoubleUnaryOperator sum() {
            DoubleUnaryOperator left = product();
            while (true) {
                if (accept("+")) {
                    left = combine(left, product(), Double::sum);
                } else if (accept("-")) {
                    left = combine(left, product(), (a, b) -> a - b);
                } else {
                    return left;
                }
            }
        }

        private DoubleUnaryOperator product() {
            DoubleUnaryOperator left = unary();
            while (true) {
                if (accept("*")) {
                    left = combine(left, unary(), (a, b) -> a * b);
                } else if (accept("/")) {
                    left = combine(left, unary(), (a, b) -> a / b);
                } else if (peek() != null && peek().startsOperand(modulusDepth > 0)) {
                    left = combine(left, power(), (a, b) -> a * b);
                } else {
                    return left;
                }
            }
        }

        private DoubleUnaryOperator unary() {
            if (accept("-")) {
                DoubleUnaryOperator operand = unary();
                return x -> -operand.applyAsDouble(x);
            }
            if (accept("+")) {
                return unary();
            }
            return power();
        }

        private DoubleUnaryOperator power() {
            DoubleUnaryOperator base = atom();
            if (accept("^")) {
                return combine(base, unary(), Math::pow);
            }
            return base;
        }

        private DoubleUnaryOperator atom() {
            Token token = peek();
            if (token == null) {
                throw new IllegalArgumentException("формула оборвана");
            }
            at++;
            switch (token.kind()) {
                case NUMBER -> {
                    double number = token.number();
                    return x -> number;
                }
                case NAME -> {
                    return name(token.text());
                }
                default -> {
                    if (token.is("(")) {
                        DoubleUnaryOperator inner = sum();
                        if (!accept(")")) {
                            throw new IllegalArgumentException("не закрыта скобка");
                        }
                        return inner;
                    }
                    if (token.is("|")) {
                        modulusDepth++;
                        DoubleUnaryOperator inner = sum();
                        modulusDepth--;
                        if (!accept("|")) {
                            throw new IllegalArgumentException("не закрыт модуль |…|");
                        }
                        return x -> Math.abs(inner.applyAsDouble(x));
                    }
                    throw new IllegalArgumentException("неожиданное «" + token.text() + "» в формуле");
                }
            }
        }

        private DoubleUnaryOperator name(String name) {
            if (name.equals(variable)) {
                usedVariable = true;
                return x -> x;
            }
            Double constant = CONSTANTS.get(name);
            if (constant != null) {
                double number = constant;
                return x -> number;
            }
            DoubleUnaryOperator function = FUNCTIONS.get(name);
            if (function != null || name.equals(LOG)) {
                if (!accept("(")) {
                    throw new IllegalArgumentException("после " + name + " нужна скобка с аргументом: "
                            + name + (name.equals(LOG) ? "(основание, x)" : "(x)"));
                }
                List<DoubleUnaryOperator> arguments = arguments(name);
                if (function != null) {
                    if (arguments.size() != 1) {
                        throw new IllegalArgumentException("у " + name + " один аргумент");
                    }
                    DoubleUnaryOperator argument = arguments.getFirst();
                    return x -> function.applyAsDouble(argument.applyAsDouble(x));
                }
                if (arguments.size() != 2) {
                    throw new IllegalArgumentException("у log два аргумента: log(основание, x)");
                }
                return combine(arguments.get(0), arguments.get(1), (base, of) -> Math.log(of) / Math.log(base));
            }
            if (variable == null && name.length() == 1) {
                throw new IllegalArgumentException("в числе не может быть переменной " + name);
            }
            throw new IllegalArgumentException("неизвестное имя " + name);
        }

        private List<DoubleUnaryOperator> arguments(String name) {
            List<DoubleUnaryOperator> arguments = new ArrayList<>();
            arguments.add(sum());
            while (accept(",")) {
                arguments.add(sum());
            }
            if (!accept(")")) {
                throw new IllegalArgumentException("не закрыта скобка после " + name);
            }
            return arguments;
        }

        private static DoubleUnaryOperator combine(
                DoubleUnaryOperator left, DoubleUnaryOperator right, DoubleBinaryOperator operation) {
            return x -> operation.applyAsDouble(left.applyAsDouble(x), right.applyAsDouble(x));
        }
    }
}
