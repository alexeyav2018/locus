package ru.locus.mastery;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.TestAccounts;
import ru.locus.TestLibrary;
import ru.locus.assignment.AssignmentId;
import ru.locus.assignment.AssignmentRepository;
import ru.locus.assignment.TheoryScope;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.file.FileKey;
import ru.locus.problem.ProblemId;
import ru.locus.problem.ProblemRepository;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.taxonomy.TaxonomyRepository;
import ru.locus.user.Role;
import ru.locus.user.UserId;
import ru.locus.work.StudentWorkId;
import ru.locus.work.StudentWorkRepository;

/**
 * Экран Владения одного Ученика (`mastery-views`): дерево с четырьмя
 * числами у узла с суждением, узел без суждения скрыт и сосчитан строкой
 * «Без отметок» (`mastery-judged-only`), фраза у Ученика без отметок, отсутствие
 * форм и полей выбора (ADR-0011), ссылка пробела в поиск по паре
 * и ссылка на экран с карточки Ученика.
 */
class MasteryOverviewScreenTest extends IntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private StudentRepository students;

    @Autowired
    private AssignmentRepository assignments;

    @Autowired
    private StudentWorkRepository works;

    @Autowired
    private ProblemRepository problems;

    @Autowired
    private TaxonomyRepository nodes;

    private UserId owner;
    private Browser teacher;
    private StudentId student;
    private TaxonomyNodeId topic;
    private TaxonomyNodeId emptySection;
    private SolutionMethodId masteredMethod;
    private SolutionMethodId gapMethod;
    private ProblemId gapProblem;

    @BeforeEach
    void logInAndMarkOneMasteredAndOneNotMasteredCell() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        owner = account.id();
        teacher = new Browser(port);
        teacher.logIn(account.login(), account.password());
        student = students.create(owner, TestLibrary.unique("Иванов Пётр"));

        topic = library.topic();
        emptySection = library.section();
        masteredMethod = library.method();
        gapMethod = library.method();
        ProblemId masteredProblem = library.problem(topic, masteredMethod);
        gapProblem = library.problem(topic, gapMethod);

        AssignmentId assignment = assignments.create(owner, student, null,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 8), TheoryScope.NONE,
                List.of(masteredProblem, gapProblem));
        mark(receive(assignment, masteredProblem), masteredMethod, "MASTERED");
        mark(receive(assignment, gapProblem), gapMethod, "NOT_MASTERED");
    }

    @Test
    void topicShowsFourNumbersAndUnjudgedSectionIsHiddenAndCounted() {
        String body = teacher.get(screen()).body();
        String topicName = nodes.findById(topic).orElseThrow().name();
        String sectionName = nodes.findById(emptySection).orElseThrow().name();

        assertThat(body).contains(topicName)
                .contains("владеет 1 · владеет неуверенно 0 · не владеет 1 · неизвестно 0");
        assertThat(body).doesNotContain(sectionName).doesNotContain("ячеек нет");
        // Тесты идут на общей базе: сколько скрыто, зависит от соседей, поэтому проверяется сама строка.
        assertThat(body).containsPattern("Без отметок: \\d+ Тем[аы]?, \\d+ Раздел");
        assertThat(body).doesNotContain("Суждений пока нет");
    }

    @Test
    void studentWithoutMarksSeesAPhraseInsteadOfTheTree() {
        StudentId unmarked = students.create(owner, TestLibrary.unique("Сидоров Иван"));

        String body = teacher.get("/mastery?student=" + unmarked.value()).body();

        assertThat(body).contains("Суждений пока нет")
                .doesNotContain("<h2>Дерево</h2>")
                .doesNotContain("<h2>По Методу</h2>")
                .doesNotContain("Без отметок");
    }

    @Test
    void pageHasNoFormsOrSelects() {
        String body = teacher.get(screen()).body();

        // Единственная форма на экране — «Выйти» в общей шапке (ADR-0042); экран по-прежнему только читает.
        String withoutLogout = body.replaceAll("(?s)<form class=\"logout\".*?</form>", "");
        assertThat(withoutLogout).doesNotContain("<form").doesNotContain("<select");
    }

    @Test
    void gapLinkLeadsToTheProblemMarkedWithThatPair() {
        String body = teacher.get(screen()).body();
        String href = "/problems?node=" + topic.value() + "&method=" + gapMethod.value();
        assertThat(body).contains("/problems?node=" + topic.value() + "&amp;method=" + gapMethod.value());

        String found = teacher.get(href).body();
        assertThat(found).contains("№ " + problems.findById(gapProblem).orElseThrow().number());
    }

    @Test
    void studentCardLinksToTheScreen() {
        String body = teacher.get("/students/" + student.value()).body();

        assertThat(body).contains("/mastery?student=" + student.value());
    }

    /**
     * Каркас рабочего места (tablet-student-mastery, Р2): слева — список
     * Учеников, его строки ведут на Владение, а не на карточку; справа —
     * переключатель «Карточка | Владение» с отмеченным Владением.
     */
    @Test
    void listBesideTheScreenLeadsToMasteryOfEachStudent() {
        StudentId other = students.create(owner, TestLibrary.unique("Смирнова Анна"));

        String body = teacher.get(screen()).body();

        assertThat(body).contains("class=\"pane pane--list\"")
                .contains("href=\"/mastery?student=" + other.value() + "\"")
                .doesNotContain("href=\"/students/" + other.value() + "\"");
        assertThat(body).contains("href=\"/students/" + student.value() + "\"")
                .containsPattern("href=\"/mastery\\?student=" + student.value() + "\" aria-current=\"page\"");
    }

    @Test
    void cardSwitchesToTheScreenAndBack() {
        String card = teacher.get("/students/" + student.value()).body();
        assertThat(card).contains("<nav class=\"views\"").contains("href=\"/mastery?student=" + student.value() + "\"");

        String screen = teacher.get(screen()).body();
        assertThat(screen).contains("<nav class=\"views\"").contains(">Карточка</a>")
                .contains("href=\"/students/" + student.value() + "\"");
    }

    /** «Следующий Ученик» ведёт на его Владение, у последнего в списке его нет. */
    @Test
    void nextStudentLeadsToTheirScreen() {
        StudentId first = students.create(owner, "Аааа " + TestLibrary.unique("Первый"));
        StudentId last = students.create(owner, "Яяяя " + TestLibrary.unique("Последний"));

        assertThat(teacher.get("/mastery?student=" + first.value()).body()).contains("Следующий Ученик");
        assertThat(teacher.get("/mastery?student=" + last.value()).body()).doesNotContain("Следующий Ученик");
    }

    /** Отбор выбывших переживает выбор Ученика: строки и переключатель его несут. */
    @Test
    void withdrawnFilterIsCarriedByTheList() {
        students.setWithdrawn(owner, student, true);

        String body = teacher.get(screen() + "&withdrawn=true").body();

        assertThat(body).contains("Ученики — выбывшие")
                .contains("/mastery?student=" + student.value() + "&amp;withdrawn=true");
    }

    @Test
    void screenWithoutAStudentParameterRedirectsToStudents() {
        Browser.Page page = teacher.get("/mastery");

        assertThat(page.redirectsTo("/students")).isTrue();
    }

    private String screen() {
        return "/mastery?student=" + student.value();
    }

    private StudentWorkId receive(AssignmentId assignment, ProblemId problem) {
        return works.create(owner, assignment, problem, LocalDate.of(2026, 9, 3), null, "",
                List.of(new FileKey(UUID.randomUUID() + ".jpg")));
    }

    /** Отметка формой «Вердикт и владение» принятой Работы, без вердикта. */
    private void mark(StudentWorkId work, SolutionMethodId method, String status) {
        teacher.postForm("/works/" + work.value() + "/verdict", List.of(
                java.util.Map.entry("verdict", ""),
                java.util.Map.entry("note", ""),
                java.util.Map.entry("topic", String.valueOf(topic.value())),
                java.util.Map.entry("method", String.valueOf(method.value())),
                java.util.Map.entry("status-0", status)));
    }
}
