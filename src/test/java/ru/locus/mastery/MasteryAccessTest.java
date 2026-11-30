package ru.locus.mastery;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.Role;
import ru.locus.work.StudentWorkId;
import ru.locus.work.StudentWorkRepository;

/**
 * Простановка отметок Владения доступна только роли Учителя. С
 * `work-mastery-at-receipt` отметки приходят формой вердикта принятой
 * Работы ({@code POST /works/{id}/verdict}), а прежний адрес
 * {@code POST /mastery} больше не принимается. `mastery-views` добавила
 * второй вход — {@code GET /mastery?student=}, экран Владения Ученика, —
 * и проверяется здесь той же тройкой.
 *
 * Как у Работ ({@code StudentWorkAccessTest}): Администратор без роли
 * Учителя получает 403 по прямому адресу, и ни одной отметки
 * не появляется; невошедший — форму входа; Учитель — переадресацию
 * на экран приёма (для простановки) или сам экран (для чтения).
 * Обстановка — через репозитории от имени Учителя.
 */
class MasteryAccessTest extends IntegrationTest {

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
    private MasteryRepository marks;

    private TestAccounts.Account owner;
    private StudentId student;
    private TaxonomyNodeId topic;
    private SolutionMethodId method;
    private ProblemId problem;
    private AssignmentId assignment;
    private StudentWorkId work;

    @BeforeEach
    void setTheScene() {
        owner = accounts.settled(Role.TEACHER);
        student = students.create(owner.id(), "Иванов Пётр");
        topic = library.topic();
        method = library.method();
        problem = library.problem(topic, method);
        LocalDate today = LocalDate.now();
        assignment = assignments.create(owner.id(), student, null, today, today.plusDays(7), TheoryScope.NONE,
                List.of(problem));
        work = works.create(owner.id(), assignment, problem, today, null, "",
                List.of(new FileKey(UUID.randomUUID() + ".jpg")));
    }

    /** Сценарий «Администратор без роли Учителя»: простановка отклонена, отметок нет. */
    @Test
    void administratorWithoutTeacherRoleIsRefused() {
        Browser administrator = loggedIn(Role.ADMINISTRATOR);

        assertThat(administrator.postForm(verdict(), form("MASTERED")).status()).isEqualTo(403);
        assertThat(marks.countByStudent(owner.id(), student)).as("ни одной отметки").isZero();
    }

    /** Тот же Администратор: экран Владения тоже недоступен. */
    @Test
    void administratorWithoutTeacherRoleIsRefusedTheScreen() {
        Browser administrator = loggedIn(Role.ADMINISTRATOR);

        assertThat(administrator.get("/mastery?student=" + student.value()).status()).isEqualTo(403);
    }

    /** Учитель к простановке допущен: ответ — переадресация на экран приёма. */
    @Test
    void teacherIsAdmitted() {
        Browser teacher = new Browser(port);
        teacher.logIn(owner.login(), owner.password());

        Browser.Page posted = teacher.postForm(verdict(), form("MASTERED"));

        assertThat(posted.redirectsTo("/works?assignment=" + assignment.value() + "&problem=" + problem.value())).isTrue();
        assertThat(marks.countByStudent(owner.id(), student)).isEqualTo(1);
    }

    /** Отдельного адреса простановки больше нет: {@code POST /mastery} отклоняется, отметок нет. */
    @Test
    void thePostToMasteryIsNoLongerAccepted() {
        Browser teacher = new Browser(port);
        teacher.logIn(owner.login(), owner.password());

        Browser.Page posted = teacher.postForm("/mastery", List.of(
                Map.entry("assignment", String.valueOf(assignment.value())),
                Map.entry("problem", String.valueOf(problem.value())),
                Map.entry("topic", String.valueOf(topic.value())),
                Map.entry("method", String.valueOf(method.value())),
                Map.entry("status", "MASTERED")));

        assertThat(posted.status()).isEqualTo(405);
        assertThat(marks.countByStudent(owner.id(), student)).isZero();
    }

    /** Учитель допущен и к экрану Владения. */
    @Test
    void teacherIsAdmittedToTheScreen() {
        Browser teacher = new Browser(port);
        teacher.logIn(owner.login(), owner.password());

        assertThat(teacher.get("/mastery?student=" + student.value()).status()).isEqualTo(200);
    }

    /** Без входа — форма входа, и ничего не записано. */
    @Test
    void withoutLoginThePostLeadsToTheLoginForm() {
        Browser visitor = new Browser(port);

        Browser.Page page = visitor.postForm(verdict(), form("MASTERED"));

        assertThat(page.redirectsTo("/login")).isTrue();
        assertThat(marks.countByStudent(owner.id(), student)).isZero();
    }

    /** Без входа экран Владения тоже ведёт на форму входа. */
    @Test
    void withoutLoginTheScreenLeadsToTheLoginForm() {
        Browser visitor = new Browser(port);

        Browser.Page page = visitor.get("/mastery?student=" + student.value());

        assertThat(page.redirectsTo("/login")).isTrue();
    }

    private String verdict() {
        return "/works/" + work.value() + "/verdict";
    }

    /** Форма «Вердикт и владение»: без вердикта, с одной ячейкой. */
    private List<Map.Entry<String, String>> form(String status) {
        return List.of(
                Map.entry("verdict", ""),
                Map.entry("note", ""),
                Map.entry("topic", String.valueOf(topic.value())),
                Map.entry("method", String.valueOf(method.value())),
                Map.entry("status-0", status));
    }

    private Browser loggedIn(Role... roles) {
        TestAccounts.Account account = accounts.settled(roles);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        return browser;
    }
}
