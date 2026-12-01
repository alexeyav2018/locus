package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.TabletBrowser.Orientation;
import ru.locus.problem.ProblemId;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.user.Role;

/**
 * Строка перехода в эмуляции планшета (design.md command-palette):
 * пункт «Перейти» открывает строку без перезагрузки, набор имени
 * показывает Ученика без перезагрузки, касание открывает его карточку,
 * номер Задачи — её страницу; без прокрутки вбок, цели не меньше 44 px.
 * Снимки — в {@code target/tablet/}.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletJumpBrowserTest extends IntegrationTest {

    /** Наименьшая цель касания (ux-concept.md, §7; {@code --tap} в locus.css). */
    private static final double TAP = 44;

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

    private TabletBrowser tablet;

    @BeforeAll
    void startTheTablet() {
        tablet = TabletBrowser.start(port);
    }

    @AfterAll
    void stopTheTablet() {
        tablet.close();
    }

    /** «Перейти» с полосы, набор части имени, касание — карточка Ученика; всё без перезагрузки. */
    @Test
    void typingANameFindsTheStudentAndTapOpensTheCard() {
        for (Orientation orientation : BOTH) {
            TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
            String surname = TestLibrary.unique("Сёмин");
            String name = surname + " Пётр";
            StudentId student = students.create(teacher.id(), name);
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, teacher);
                page.navigate("/");
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);

                page.locator(".rail a.raillink[href='/go']").tap();
                page.waitForURL(url -> url.endsWith("/go"));
                page.locator(".rail a.raillink[href='/go'][aria-current=page]").waitFor();
                Locator input = page.locator("#jump-q");
                input.waitFor();
                assertThat(page.evaluate(READ_MARK)).as(orientation.name() + " строка").isEqualTo(UNCHANGED);

                input.fill(surname.toLowerCase().replace('ё', 'е'));
                Locator found = page.locator("#jump-results a[href='/students/" + student.value() + "']");
                found.waitFor();
                assertThat(page.evaluate(READ_MARK)).as(orientation.name() + " набор").isEqualTo(UNCHANGED);
                assertThat(input.inputValue()).as("поле осталось с набранным")
                        .isEqualTo(surname.toLowerCase().replace('ё', 'е'));
                TabletBrowser.shot(page, orientation.name() + "-jump-student");
                assertThat(sideways(page)).as(orientation.name()).isFalse();
                assertThat(tooSmall(page, ".rail a, .jump-input, .jump-form button, #jump-results a"))
                        .as(orientation.name()).isEmpty();

                found.tap();
                page.waitForURL(url -> url.contains("/students/" + student.value()));
                page.locator("#card h1").filter(new Locator.FilterOptions().setHasText(name)).waitFor();
                assertThat(page.evaluate(READ_MARK)).as(orientation.name() + " карточка").isEqualTo(UNCHANGED);
            }
        }
    }

    /** Номер Задачи — её строка в найденном, касание — страница Задачи без перезагрузки. */
    @Test
    void aProblemNumberLeadsToItsPage() {
        for (Orientation orientation : BOTH) {
            TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
            ProblemId problem = library.renderableProblem(library.topic());
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, teacher);
                page.navigate("/go");
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);

                page.locator("#jump-q").fill(String.valueOf(problem.value()));
                Locator found = page.locator("#jump-results a[href='/problems/" + problem.value() + "']");
                found.waitFor();
                TabletBrowser.shot(page, orientation.name() + "-jump-problem");
                assertThat(sideways(page)).as(orientation.name()).isFalse();

                found.tap();
                page.waitForURL(url -> url.endsWith("/problems/" + problem.value()));
                page.locator("h1").filter(new Locator.FilterOptions().setHasText("Задача № " + problem.value()))
                        .waitFor();
                assertThat(page.evaluate(READ_MARK)).as(orientation.name()).isEqualTo(UNCHANGED);
            }
        }
    }

    /** Пустая строка — все действия роли; ни прокрутки вбок, ни мелких целей. */
    @Test
    void emptyLineListsActionsWithLargeTargets() {
        for (Orientation orientation : BOTH) {
            TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, teacher);
                page.navigate("/go");
                page.waitForLoadState();
                page.locator("#jump-actions").waitFor();
                TabletBrowser.shot(page, orientation.name() + "-jump-actions");

                assertThat(page.locator("nav.rail").isVisible()).isTrue();
                assertThat(sideways(page)).as(orientation.name()).isFalse();
                assertThat(tooSmall(page, ".rail a, .rail button, .jump-input, .jump-form button, .picklist a"))
                        .as(orientation.name()).isEmpty();
            }
        }
    }

    private static boolean sideways(Page page) {
        return (Boolean) page.evaluate(
                "() => document.documentElement.scrollWidth > document.documentElement.clientWidth");
    }

    /** Видимые элементы по выборке, у которых меньшая сторона меньше {@link #TAP}. */
    @SuppressWarnings("unchecked")
    private static List<String> tooSmall(Page page, String selector) {
        return (List<String>) page.evaluate("""
                ([selector, tap]) => [...document.querySelectorAll(selector)]
                    .filter(e => e.getClientRects().length > 0)
                    .map(e => [e, e.getBoundingClientRect()])
                    .filter(([e, r]) => r.width > 0 && (r.width < tap || r.height < tap))
                    .map(([e, r]) => e.textContent.trim().replace(/\\s+/g, ' ')
                        + ' ' + Math.round(r.width) + '×' + Math.round(r.height))
                """, List.of(selector, TAP));
    }
}
