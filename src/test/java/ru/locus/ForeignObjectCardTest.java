package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.assignment.AssignmentId;
import ru.locus.assignment.AssignmentRepository;
import ru.locus.assignment.TheoryScope;
import ru.locus.lesson.LessonId;
import ru.locus.lesson.LessonRepository;
import ru.locus.lesson.LessonTiming;
import ru.locus.problem.ProblemId;
import ru.locus.student.GroupId;
import ru.locus.student.GroupRepository;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.theory.TheoryMaterialId;
import ru.locus.user.Role;
import ru.locus.warmup.WarmupId;
import ru.locus.warmup.WarmupRepository;

/**
 * Объект чужого раздела — самостоятельной карточкой в разделе пришедшего
 * (ADR-0068, design.md foreign-object-card, Р2, Р3, Р6, Р7): полоса отмечает
 * раздел пришедшего, списка раздела объекта нет, «← Назад» ведёт на {@code from};
 * вход в раздел и объект с главной — в своём разделе.
 */
class ForeignObjectCardTest extends IntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private StudentRepository students;

    @Autowired
    private GroupRepository groups;

    @Autowired
    private AssignmentRepository assignments;

    @Autowired
    private WarmupRepository warmups;

    @Autowired
    private LessonRepository lessons;

    private Browser teacher;
    private TaxonomyNodeId topic;
    private ProblemId problem;
    private TheoryMaterialId material;
    private StudentId student;
    private GroupId group;
    private AssignmentId assignment;
    private WarmupId warmup;
    private LessonId lesson;
    private LocalDate firstMeeting;
    private TestAccounts.Account account;

    @BeforeEach
    void setUp() {
        LoggedIn.as(Role.ADMINISTRATOR);
        topic = library.topic();
        problem = library.problem(topic);
        material = library.material(topic, TestLibrary.unique("Конспект"));
        account = accounts.settled(Role.TEACHER);
        student = students.create(account.id(), TestLibrary.unique("Иванов Пётр"));
        group = groups.create(account.id(), TestLibrary.unique("9Б"));
        groups.setMembers(account.id(), group, List.of(student));
        LocalDate today = LocalDate.now();
        assignment = assignments.create(account.id(), student, null, today, today.plusDays(7),
                TheoryScope.TOPICS, List.of(problem));
        warmup = warmups.create(account.id(), today, null, List.of(student), List.of(problem));
        firstMeeting = today.plusDays(1);
        lesson = lessons.create(account.id(), student, LessonTiming.once(firstMeeting, LocalTime.of(17, 0), 60));
        teacher = new Browser(port);
        teacher.logIn(account.login(), account.password());
    }

    @AfterEach
    void logOut() {
        LoggedIn.nobody();
    }

    @Test
    void studentFromGroupAssignmentWarmupAndLessonStaysInTheirSection() {
        solo("/students/" + student.value(), "/groups/" + group.value(), "groups");
        solo("/students/" + student.value(), "/assignments/" + assignment.value(), "assignments");
        solo("/students/" + student.value(), "/warmups/" + warmup.value(), "warmups");
        solo("/students/" + student.value(), "/schedule/lessons/" + lesson.value(), "schedule");
    }

    @Test
    void groupFromStudentAndLessonStaysInTheirSection() {
        solo("/groups/" + group.value(), "/students/" + student.value(), "students");
        solo("/groups/" + group.value(), "/schedule/lessons/" + lesson.value(), "schedule");
    }

    @Test
    void problemAndTheoryFromPersonalPagesStayInTheirSection() {
        solo("/problems/" + problem.value(), "/assignments/" + assignment.value(), "assignments");
        solo("/problems/" + problem.value(), "/works?assignment=" + assignment.value(), "assignments");
        solo("/problems/" + problem.value(), "/warmups/" + warmup.value(), "warmups");
        solo("/problems/" + problem.value(), "/taxonomy?node=" + topic.value(), "taxonomy");
        solo("/theory/" + material.value(), "/assignments/" + assignment.value(), "assignments");
    }

    @Test
    void personalCardsHaveASoloViewToo() {
        solo("/mastery?student=" + student.value(), "/groups/" + group.value(), "groups");
        solo("/assignments/" + assignment.value(), "/students/" + student.value(), "students");
        solo("/warmups/" + warmup.value(), "/students/" + student.value(), "students");
        solo("/schedule/lessons/" + lesson.value(), "/students/" + student.value(), "students");
        solo("/schedule/lessons/" + lesson.value() + "/meetings/" + firstMeeting, "/students/" + student.value(),
                "students");
    }

    @Test
    void soloStudentCardKeepsItsViewOnSwitchAndHidesNext() {
        String card = page("/students/" + student.value() + "?from=" + encoded("/groups/" + group.value()));

        assertThat(card).as("«Владение» несёт тот же возврат")
                .contains("/mastery?student=" + student.value() + "&amp;from=%2Fgroups%2F" + group.value())
                .doesNotContain("Следующий Ученик");
    }

    @Test
    void transitionLinksCarryTheirPageAndReplaceMain() {
        assertThat(page("/assignments/" + assignment.value()))
                .contains("/students/" + student.value() + "?from=/assignments/" + assignment.value())
                .contains("/theory/" + material.value() + "?from=/assignments/" + assignment.value());
        assertThat(page("/warmups/" + warmup.value()))
                .contains("/students/" + student.value() + "?from=/warmups/" + warmup.value());
        assertThat(page("/students/" + student.value()))
                .contains("/groups/" + group.value() + "?from=/students/" + student.value());
    }

    @Test
    void sectionEntriesAndObjectsFromHomeOpenInTheirOwnSection() {
        String entry = page("/students?from=" + encoded("/groups/" + group.value()));
        assertThat(entry).contains("data-section=\"students\"").contains("pane--list");

        String fromHome = page("/students/" + student.value() + "?from=%2F");
        assertThat(fromHome).contains("data-section=\"students\"").contains("pane--list")
                .doesNotContain("class=\"solo-back\"");

        String fromJump = page("/students/" + student.value() + "?from=" + encoded("/go?q=Иван"));
        assertThat(fromJump).contains("pane--list").doesNotContain("class=\"solo-back\"");

        String plain = page("/students/" + student.value());
        assertThat(plain).contains("pane--list").contains("← К списку").doesNotContain("class=\"solo-back\"");
    }

    @Test
    void actionOnASoloCardKeepsItSolo() {
        String fromStudent = "/students/" + student.value();

        Browser.Page renamed = teacher.postForm("/groups/" + group.value() + "/name?from=" + encoded(fromStudent),
                java.util.Map.of("name", TestLibrary.unique("10А")));
        assertThat(renamed.location()).as("переименование несёт возврат").contains("from=");
        assertSolo(page(relative(renamed.location())), fromStudent, "students");

        Browser.Page moved = teacher.postForm(
                "/assignments/" + assignment.value() + "/due-date?from=" + encoded(fromStudent),
                java.util.Map.of("dueDate", LocalDate.now().plusDays(10).toString()));
        assertThat(moved.location()).as("перенос срока несёт возврат").contains("from=");
        assertSolo(page(relative(moved.location())), fromStudent, "students");
    }

    @Test
    void deletionOnASoloCardLeadsToFrom() {
        String fromStudent = "/students/" + student.value();
        deletedTo("/assignments/" + assignment.value() + "/deletion", fromStudent);
        deletedTo("/warmups/" + warmup.value() + "/deletion", fromStudent);
        deletedTo("/schedule/lessons/" + lesson.value() + "/deletion", fromStudent);
        deletedTo("/groups/" + group.value() + "/deletion", fromStudent);

        StudentId free = students.create(account.id(), TestLibrary.unique("Петров Иван"));
        GroupId other = groups.create(account.id(), TestLibrary.unique("8А"));
        groups.setMembers(account.id(), other, List.of(free));
        deletedTo("/students/" + free.value() + "/deletion", "/groups/" + other.value());
    }

    @Test
    void deletionWithoutFromStillLeadsToTheSectionList() {
        Browser.Page deleted = teacher.postForm("/warmups/" + warmup.value() + "/deletion", java.util.Map.of());
        assertThat(deleted.location()).as("без возврата — список раздела").contains("/warmups")
                .doesNotContain("/warmups/" + warmup.value());
    }

    @Test
    void refusedDeletionRendersTheSameSoloCard() {
        String fromGroup = "/groups/" + group.value();
        Browser.Page refused = teacher.postForm(
                "/students/" + student.value() + "/deletion?from=" + encoded(fromGroup), java.util.Map.of());

        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body()).contains("class=\"alert\"");
        assertSolo(refused.body(), fromGroup, "groups");
    }

    /** Удаление со страницы, открытой с {@code from}, переадресует прямо на {@code from}. */
    private void deletedTo(String action, String from) {
        Browser.Page deleted = teacher.postForm(action + "?from=" + encoded(from), java.util.Map.of());
        assertThat(deleted.status()).as(action).isIn(302, 303);
        assertThat(java.net.URI.create(deleted.location()).getPath()).as(action).isEqualTo(from);
        assertThat(java.net.URI.create(deleted.location()).getQuery()).as(action).isNull();
    }

    private static String relative(String location) {
        java.net.URI uri = java.net.URI.create(location);
        return uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
    }

    /** Страница {@code address}, открытая с {@code from}, рисуется самостоятельной в разделе {@code section}. */
    private void solo(String address, String from, String section) {
        assertSolo(page(address + (address.contains("?") ? "&" : "?") + "from=" + encoded(from)), from, section);
    }

    private static void assertSolo(String body, String from, String section) {
        assertThat(body).as("самостоятельно с %s", from)
                .contains("<main id=\"main\"")
                .containsPattern("<main [^>]*data-section=\"" + section + "\"")
                .containsPattern("<a [^>]*aria-current=\"page\"[^>]*data-section=\"" + section + "\"")
                .doesNotContain("pane--list")
                .doesNotContain("← К списку")
                .contains("class=\"solo-back\"")
                .contains("href=\"" + from.replace("&", "&amp;") + "\"")
                .contains("← Назад");
    }

    private String page(String address) {
        Browser.Page page = teacher.get(address);
        assertThat(page.status()).as(address).isEqualTo(200);
        return page.body();
    }

    private static String encoded(String address) {
        return java.net.URLEncoder.encode(address, java.nio.charset.StandardCharsets.UTF_8);
    }
}
