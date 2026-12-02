package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.TabletBrowser.Orientation;
import ru.locus.assignment.AssignmentId;
import ru.locus.assignment.AssignmentRepository;
import ru.locus.assignment.TheoryScope;
import ru.locus.problem.ProblemId;
import ru.locus.student.GroupId;
import ru.locus.student.GroupRepository;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.user.Role;

/**
 * Самостоятельная карточка объекта чужого раздела в эмуляции планшета
 * (design.md foreign-object-card, Р5, Р7): Ученик, открытый из Группы,
 * и Задача, открытая из Задания, приходят без перезагрузки страницы,
 * полоса разделов остаётся на разделе пришедшего, левой панели нет,
 * «← Назад» возвращает на страницу, откуда пришли, — тоже без перезагрузки.
 *
 * Отметка полосы проверяется по {@code aria-current}: её переносит
 * {@code locus.js} по {@code data-section} новой основной области.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletForeignCardBrowserTest extends IntegrationTest {

    private static final List<Orientation> BOTH = List.of(TabletBrowser.LANDSCAPE, TabletBrowser.PORTRAIT);

    private static final String MARK = "() => { window.locusMark = 'не перезагружалась'; }";
    private static final String READ_MARK = "() => window.locusMark";
    private static final String UNCHANGED = "не перезагружалась";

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

    private TabletBrowser tablet;

    @BeforeAll
    void startTheTablet() {
        tablet = TabletBrowser.start(port);
    }

    @AfterAll
    void stopTheTablet() {
        tablet.close();
    }

    /** Ученик из состава Группы: раздел «Группы», без списка Учеников, «← Назад» — к Группе. */
    @Test
    void studentFromAGroupStaysInGroups() {
        for (Orientation orientation : BOTH) {
            TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
            String name = TestLibrary.unique("Иванов Пётр");
            StudentId student = students.create(teacher.id(), name);
            GroupId group = groups.create(teacher.id(), TestLibrary.unique("9Б"));
            groups.setMembers(teacher.id(), group, List.of(student));

            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, teacher);
                page.navigate("/groups/" + group.value());
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);
                assertRailOn(page, "groups");

                page.locator("#card .picklist a").filter(new Locator.FilterOptions().setHasText(name)).tap();
                page.waitForURL(url -> url.contains("/students/" + student.value()));
                page.locator("main h1").filter(new Locator.FilterOptions().setHasText(name)).waitFor();
                TabletBrowser.shot(page, orientation.name() + "-foreign-student");

                assertRailOn(page, "groups");
                assertThat(page.locator(".pane--list").count()).as(orientation.name() + ": левой панели нет")
                        .isZero();
                assertThat(page.locator(".solo-back a").isVisible()).as(orientation.name()).isTrue();

                page.locator(".solo-back a").tap();
                page.waitForURL(url -> url.contains("/groups/" + group.value()));
                page.locator("#card .picklist a").filter(new Locator.FilterOptions().setHasText(name)).waitFor();
                assertThat(page.locator(".pane--list").count()).as(orientation.name() + ": список Групп вернулся")
                        .isPositive();
                assertRailOn(page, "groups");

                assertThat(page.evaluate(READ_MARK)).as(orientation.name()).isEqualTo(UNCHANGED);
            }
        }
    }

    /** Задача из Задания: раздел «Задания», без поиска, «← Назад» — к Заданию. */
    @Test
    void problemFromAnAssignmentStaysInAssignments() {
        for (Orientation orientation : BOTH) {
            TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
            ProblemId problem = library.renderableProblem(library.topic());
            StudentId student = students.create(teacher.id(), TestLibrary.unique("Петрова Анна"));
            LocalDate today = LocalDate.now();
            AssignmentId assignment = assignments.create(teacher.id(), student, null, today, today.plusDays(7),
                    TheoryScope.NONE, List.of(problem));

            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, teacher);
                page.navigate("/assignments/" + assignment.value());
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);
                assertRailOn(page, "assignments");

                page.locator("a.grow[href*='/problems/" + problem.value() + "']").tap();
                page.waitForURL(url -> url.contains("/problems/" + problem.value()));
                page.locator(".solo-back a").waitFor();
                TabletBrowser.shot(page, orientation.name() + "-foreign-problem");

                assertRailOn(page, "assignments");
                assertThat(page.locator(".pane--list").count()).as(orientation.name() + ": левой панели нет")
                        .isZero();

                page.locator(".solo-back a").tap();
                page.waitForURL(url -> url.contains("/assignments/" + assignment.value()));
                page.locator("a.grow[href*='/problems/" + problem.value() + "']").waitFor();
                assertRailOn(page, "assignments");

                assertThat(page.evaluate(READ_MARK)).as(orientation.name()).isEqualTo(UNCHANGED);
            }
        }
    }

    /** Отмечен ровно один пункт полосы — раздел {@code section}. */
    @SuppressWarnings("unchecked")
    private static void assertRailOn(Page page, String section) {
        List<String> current = (List<String>) page.evaluate("""
                () => [...document.querySelectorAll('.rail a.raillink[aria-current=page]')]
                    .map(a => a.getAttribute('data-section'))
                """);
        assertThat(current).as("отмечен на полосе").containsExactly(section);
    }
}
