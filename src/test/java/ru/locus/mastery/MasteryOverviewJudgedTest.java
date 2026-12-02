package ru.locus.mastery;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import ru.locus.dictionary.SolutionMethod;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.student.Student;
import ru.locus.student.StudentId;
import ru.locus.taxonomy.TaxonomyNode;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.UserId;

/**
 * `mastery-judged-only`: экран Владения показывает только строки с суждением
 * и называет скрытое числом; распределения показанных строк прежние.
 * Без базы — отбор идёт над уже посчитанным {@link MasteryOverview}.
 */
class MasteryOverviewJudgedTest {

    private static final Student STUDENT = new Student(new StudentId(1), new UserId(1), "Иванов Пётр", false);

    private static final Distribution JUDGED_TOPIC = new Distribution(1, 0, 1, 2);
    private static final Distribution UNJUDGED_TOPIC = new Distribution(0, 0, 0, 3);

    private long nextId = 1;

    @Test
    void oneJudgedTopicOfFiveLeavesThatTopicAndItsSection() {
        List<MasteryBranch> topics = new ArrayList<>();
        MasteryBranch judgedTopic = topic("Уравнения", JUDGED_TOPIC);
        topics.add(judgedTopic);
        for (int i = 0; i < 4; i++) {
            topics.add(topic("Тема " + i, UNJUDGED_TOPIC));
        }
        MasteryBranch algebra = section("Алгебра", topics);
        MasteryOfMethodRow judgedMethod = method("Замена переменной", new Distribution(1, 0, 0, 1));
        MasteryOfMethodRow unjudgedMethod = method("Подстановка", new Distribution(0, 0, 0, 4));

        MasteryOverview overview = new MasteryOverview(STUDENT, List.of(algebra),
                List.of(judgedMethod, unjudgedMethod), List.of());

        assertThat(overview.hasJudgements()).isTrue();
        assertThat(overview.judgedTree()).hasSize(1);
        MasteryBranch shownSection = overview.judgedTree().getFirst();
        assertThat(shownSection.node()).isEqualTo(algebra.node());
        assertThat(shownSection.distribution()).isEqualTo(algebra.distribution());
        assertThat(shownSection.children()).containsExactly(judgedTopic);
        assertThat(overview.judgedMethods()).containsExactly(judgedMethod);
        assertThat(overview.unjudged()).isEqualTo(new Unjudged(4, 0, 1));
        assertThat(overview.unjudged().treeLine()).isEqualTo("Без отметок: 4 Темы");
        assertThat(overview.unjudged().methodLine()).isEqualTo("Без отметок: 1 Метод");
    }

    @Test
    void sectionWithoutJudgementsIsHiddenWithItsWholeSubtreeAndCounted() {
        MasteryBranch geometry = section("Геометрия", List.of(
                section("Планиметрия", List.of(topic("Треугольники", UNJUDGED_TOPIC))),
                topic("Пустая Тема", Distribution.empty())));
        MasteryBranch algebra = section("Алгебра", List.of(topic("Уравнения", JUDGED_TOPIC)));

        MasteryOverview overview = new MasteryOverview(STUDENT, List.of(algebra, geometry), List.of(), List.of());

        assertThat(overview.judgedTree()).extracting(branch -> branch.node().name()).containsExactly("Алгебра");
        assertThat(overview.unjudged()).isEqualTo(new Unjudged(2, 2, 0));
        assertThat(overview.unjudged().treeLine()).isEqualTo("Без отметок: 2 Темы, 2 Раздела");
        assertThat(overview.unjudged().methodLine()).isEmpty();
    }

    @Test
    void studentWithoutMarksHasNothingToShow() {
        MasteryBranch algebra = section("Алгебра", List.of(topic("Уравнения", UNJUDGED_TOPIC)));

        MasteryOverview overview = new MasteryOverview(STUDENT, List.of(algebra),
                List.of(method("Замена переменной", new Distribution(0, 0, 0, 3))), List.of());

        assertThat(overview.hasJudgements()).isFalse();
        assertThat(overview.judgedTree()).isEmpty();
        assertThat(overview.judgedMethods()).isEmpty();
    }

    @Test
    void nothingHiddenGivesNoLine() {
        assertThat(new Unjudged(0, 0, 0).treeLine()).isEmpty();
        assertThat(new Unjudged(0, 0, 0).methodLine()).isEmpty();
    }

    @Test
    void wordsAgreeWithTheNumber() {
        assertThat(Unjudged.counted(1, "Тема", "Темы", "Тем")).isEqualTo("1 Тема");
        assertThat(Unjudged.counted(2, "Тема", "Темы", "Тем")).isEqualTo("2 Темы");
        assertThat(Unjudged.counted(5, "Тема", "Темы", "Тем")).isEqualTo("5 Тем");
        assertThat(Unjudged.counted(11, "Тема", "Темы", "Тем")).isEqualTo("11 Тем");
        assertThat(Unjudged.counted(14, "Тема", "Темы", "Тем")).isEqualTo("14 Тем");
        assertThat(Unjudged.counted(21, "Тема", "Темы", "Тем")).isEqualTo("21 Тема");
        assertThat(Unjudged.counted(112, "Тема", "Темы", "Тем")).isEqualTo("112 Тем");
        assertThat(Unjudged.counted(23, "Раздел", "Раздела", "Разделов")).isEqualTo("23 Раздела");
    }

    private MasteryBranch topic(String name, Distribution distribution) {
        return new MasteryBranch(new TaxonomyNode(new TaxonomyNodeId(nextId++), name, null, 0),
                distribution, List.of());
    }

    private MasteryBranch section(String name, List<MasteryBranch> children) {
        Distribution sum = Distribution.empty();
        for (MasteryBranch child : children) {
            sum = sum.plus(child.distribution());
        }
        return new MasteryBranch(new TaxonomyNode(new TaxonomyNodeId(nextId++), name, null, children.size()),
                sum, children);
    }

    private MasteryOfMethodRow method(String name, Distribution distribution) {
        return new MasteryOfMethodRow(new SolutionMethod(new SolutionMethodId(nextId++), name), distribution);
    }
}
