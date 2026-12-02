package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
 * Самостоятельный вид не ослабляет границу общего и личного (ADR-0068,
 * design.md foreign-object-card): чужой объект личного контура, открытый
 * с {@code from} своей страницы, — по-прежнему 404, а Задача и теория
 * общей библиотеки видны любому Учителю и самостоятельной карточкой.
 */
class ForeignObjectCardIsolationTest extends IntegrationTest {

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
    private ProblemId problem;
    private TheoryMaterialId material;
    private String ownPage;
    private StudentId foreignStudent;
    private GroupId foreignGroup;
    private AssignmentId foreignAssignment;
    private WarmupId foreignWarmup;
    private LessonId foreignLesson;

    @BeforeEach
    void setUp() {
        LoggedIn.as(Role.ADMINISTRATOR);
        TaxonomyNodeId topic = library.topic();
        problem = library.problem(topic);
        material = library.material(topic, TestLibrary.unique("Конспект"));
        LocalDate today = LocalDate.now();

        TestAccounts.Account own = accounts.settled(Role.TEACHER);
        GroupId ownGroup = groups.create(own.id(), TestLibrary.unique("9Б"));
        ownPage = "/groups/" + ownGroup.value();

        TestAccounts.Account other = accounts.settled(Role.TEACHER);
        foreignStudent = students.create(other.id(), TestLibrary.unique("Чужой Ученик"));
        foreignGroup = groups.create(other.id(), TestLibrary.unique("Чужая"));
        foreignAssignment = assignments.create(other.id(), foreignStudent, null, today, today.plusDays(7),
                TheoryScope.TOPICS, List.of(problem));
        foreignWarmup = warmups.create(other.id(), today, null, List.of(foreignStudent), List.of(problem));
        foreignLesson = lessons.create(other.id(), foreignStudent,
                LessonTiming.once(today.plusDays(1), LocalTime.of(17, 0), 60));

        teacher = new Browser(port);
        teacher.logIn(own.login(), own.password());
    }

    @AfterEach
    void logOut() {
        LoggedIn.nobody();
    }

    @Test
    void foreignPersonalObjectsStayHiddenWithOwnFrom() {
        for (String address : List.of(
                "/students/" + foreignStudent.value(),
                "/mastery?student=" + foreignStudent.value(),
                "/groups/" + foreignGroup.value(),
                "/assignments/" + foreignAssignment.value(),
                "/warmups/" + foreignWarmup.value(),
                "/schedule/lessons/" + foreignLesson.value())) {
            assertThat(teacher.get(withFrom(address)).status()).as(address).isEqualTo(404);
        }
    }

    @Test
    void libraryIsSeenByEveryTeacherAsASoloCard() {
        for (String address : List.of("/problems/" + problem.value(), "/theory/" + material.value())) {
            Browser.Page page = teacher.get(withFrom(address));
            assertThat(page.status()).as(address).isEqualTo(200);
            assertThat(page.body()).as(address).contains("data-section=\"groups\"").contains("← Назад");
        }
    }

    private String withFrom(String address) {
        return address + (address.contains("?") ? "&" : "?") + "from="
                + URLEncoder.encode(ownPage, StandardCharsets.UTF_8);
    }
}
