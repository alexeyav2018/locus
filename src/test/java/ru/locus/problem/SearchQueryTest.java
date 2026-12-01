package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import ru.locus.dictionary.CharacteristicId;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.taxonomy.TaxonomyNodeId;

/**
 * Адреса экрана поиска на каркасе рабочего места (design.md
 * tablet-search-issue, Р1): строка найденного — тот же поиск с выбранной
 * Задачей, «К списку» — тот же поиск без неё.
 */
class SearchQueryTest {

    @Test
    void emptySearchIsTheBareScreen() {
        SearchQuery query = SearchQuery.of(ProblemFilter.empty());

        assertThat(query.link()).isEqualTo("/problems");
        assertThat(query.with(new ProblemId(7))).isEqualTo("/problems?problem=7");
        assertThat(query.conditions()).isZero();
        assertThat(query.byNumbers()).isFalse();
    }

    @Test
    void conditionsSurviveTheChosenProblem() {
        SearchQuery query = SearchQuery.of(new ProblemFilter(new TaxonomyNodeId(3),
                List.of(new SolutionMethodId(5), new SolutionMethodId(8)), MatchMode.ALL,
                List.of(new CharacteristicId(2)), null, ExamPart.SECOND));

        assertThat(query.link()).isEqualTo(
                "/problems?node=3&method=5&method=8&methodMode=ALL"
                        + "&characteristic=2&characteristicMode=ANY&part=SECOND");
        assertThat(query.with(new ProblemId(12))).endsWith("&part=SECOND&problem=12");
        assertThat(query.conditions()).isEqualTo(4);
    }

    @Test
    void modeIsCarriedOnlyWithItsValues() {
        SearchQuery query = SearchQuery.of(new ProblemFilter(null, List.of(), MatchMode.ALL,
                List.of(), MatchMode.ALL, null));

        assertThat(query.link()).isEqualTo("/problems");
    }

    @Test
    void numbersAreEncodedAndReplaceTheConditions() {
        SearchQuery query = SearchQuery.ofNumbers("12, 7;\n3");

        assertThat(query.byNumbers()).isTrue();
        assertThat(query.conditions()).isZero();
        assertThat(query.link()).isEqualTo("/problems?numbers=12,%207;%0A3");
        assertThat(query.with(new ProblemId(4))).isEqualTo("/problems?numbers=12,%207;%0A3&problem=4");
    }

    @Test
    void numberCountNamesDistinctNumbersOfTheSearch() {
        assertThat(SearchQuery.ofNumbers("12, 3, 3").numberCount()).isEqualTo(2);
        assertThat(SearchQuery.of(ProblemFilter.empty()).numberCount()).isZero();
        assertThat(SearchQuery.ofNumbers("3, пять").numberCount()).isZero();
        assertThat(SearchQuery.ofNumbers("  ").numberCount()).isZero();
    }
}
