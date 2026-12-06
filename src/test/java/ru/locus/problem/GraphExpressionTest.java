package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Формула графика в школьной записи (figure-graph, ADR-0073, п. 4):
 * свой разборщик, отказы по-русски, вне области — {@code NaN}.
 */
class GraphExpressionTest {

    private static double at(String formula, double x) {
        return GraphExpression.parse(formula, "x").at(x);
    }

    @ParameterizedTest(name = "{0} при x = {1} даёт {2}")
    @CsvSource(delimiter = ';', value = {
            "1 + 2 * 3; 0; 7",
            "(1 + 2) * 3; 0; 9",
            "-x^2; 3; -9",
            "2^3^2; 0; 512",
            "2^-x; 1; 0.5",
            "2x; 3; 6",
            "2(x+1); 3; 8",
            "(x+1)(x-1); 3; 8",
            "x(x-1); 3; 6",
            "2pi; 0; 6.283185307179586",
            "pi(x-2); 3; 3.141592653589793",
            "cos(2 pi x); 0.5; -1",
            "4 - 2sin(pi(x-2)/2); 3; 2",
            "|x-1|; -2; 3",
            "2|x|; -2; 4",
            "abs(x); -5; 5",
            "log(2, 8); 0; 3",
            "log(1/2, x); 4; -2",
            "lg(1000); 0; 3",
            "ln(e^2); 0; 2",
            "sqrt(x); 9; 3",
            "exp(0); 0; 1",
            "tg(pi/4); 0; 1",
            "tan(pi/4); 0; 1",
            "ctg(pi/4); 0; 1",
            "cot(pi/4); 0; 1",
            "arctg(1); 0; 0.7853981633974483",
            "arcsin(1); 0; 1.5707963267948966",
            "16/x; 4; 4",
            "(1/2)^x; 2; 0.25",
            "3 − x; 1; 2",
            "2·x; 3; 6",
            "X + 1; 1; 2",
    })
    void computesTheSchoolNotation(String formula, double x, double expected) {
        assertThat(at(formula, x)).isCloseTo(expected, within(1e-12));
    }

    @Test
    void outsideTheDomainIsNotANumberRatherThanARefusal() {
        assertThat(at("ln(x)", -1)).isNaN();
        assertThat(at("sqrt(x)", -4)).isNaN();
        assertThat(at("1/x", 0)).isInfinite();
    }

    @Test
    void knowsWhetherTheVariableIsUsed() {
        assertThat(GraphExpression.parse("2^x", "x").usesVariable()).isTrue();
        assertThat(GraphExpression.parse("2^3", "x").usesVariable()).isFalse();
    }

    @Test
    void theVariableIsTheNameOfTheAxis() {
        assertThat(GraphExpression.parse("cos(2 pi t)", "t").at(0.5)).isCloseTo(-1, within(1e-12));
        assertThatThrownBy(() -> GraphExpression.parse("cos(2 pi x)", "t"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("неизвестное имя x");
    }

    @Test
    void numbersAreFormulasWithoutVariable() {
        assertThat(GraphExpression.number("1/6")).isCloseTo(1.0 / 6, within(1e-15));
        assertThat(GraphExpression.number("-0.5")).isEqualTo(-0.5);
        assertThat(GraphExpression.number("pi/2")).isCloseTo(Math.PI / 2, within(1e-15));
        assertThatThrownBy(() -> GraphExpression.number("2x"))
                .hasMessageContaining("в числе не может быть переменной x");
        assertThatThrownBy(() -> GraphExpression.number("1/0"))
                .hasMessageContaining("не даёт числа");
    }

    @ParameterizedTest(name = "{0} — отказ «{1}»")
    @CsvSource(delimiter = ';', value = {
            "2^^x; неожиданное «^»",
            "sinh(x); неизвестное имя sinh",
            "x y; неизвестное имя y",
            "(x + 1; не закрыта скобка",
            "x + 1); лишняя закрывающая скобка",
            "|x - 1; не закрыт модуль",
            "sin x; после sin нужна скобка",
            "sin(x, 2); у sin один аргумент",
            "log(8); у log два аргумента",
            "x +; формула оборвана",
            "2 # x; непонятный знак «#»",
            "'  '; пустая формула",
            "0,5; неожиданное «,»",
    })
    void refusesWithTheCauseInRussian(String formula, String cause) {
        assertThatThrownBy(() -> GraphExpression.parse(formula, "x"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(cause);
    }
}
