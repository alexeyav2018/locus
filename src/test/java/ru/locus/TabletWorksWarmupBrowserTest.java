package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import ru.locus.mastery.MasteryRepository;
import ru.locus.mastery.MasteryStatus;
import ru.locus.problem.ProblemId;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.Role;
import ru.locus.warmup.WarmupId;
import ru.locus.warmup.WarmupOutcome;
import ru.locus.warmup.WarmupRepository;
import ru.locus.work.StudentWork;
import ru.locus.work.StudentWorkRepository;
import ru.locus.work.Verdict;

/**
 * Приём Работ и Разминка на каркасе рабочего места в эмуляции планшета
 * (design.md tablet-works-warmup): касание Задачи меняет карточку,
 * приём без файла с вердиктом и отметкой Владения меняет обе панели,
 * итоги Разминки и отметка сохраняются — всё без перезагрузки страницы;
 * сегменты выбора — цель пальцу не меньше 44 px; вбок ничего
 * не прокручивается.
 *
 * Обстановка — своя на каждый сеанс: Учитель, Ученик, две Задачи
 * на одной Теме с разными Методами, Задание с обеими и Разминка с обеими.
 * Снимки — в {@code target/tablet/}, для глаза.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletWorksWarmupBrowserTest extends IntegrationTest {

    /** Наименьшая цель касания (ux-concept.md, §7; {@code --tap} в locus.css). */
    private static final double TAP = 44;

    private static final List<Orientation> BOTH = List.of(TabletBrowser.LANDSCAPE, TabletBrowser.PORTRAIT);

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
    private WarmupRepository warmups;

    @Autowired
    private StudentWorkRepository works;

    @Autowired
    private MasteryRepository mastery;

    private TabletBrowser tablet;

    @BeforeAll
    void startTheTablet() {
        tablet = TabletBrowser.start(port);
    }

    @AfterAll
    void stopTheTablet() {
        tablet.close();
    }

    /**
     * Касание Задачи, приём без файла с вердиктом и отметкой, состояние
     * в списке и «Следующая Задача» — в обеих ориентациях без перезагрузки.
     */
    @Test
    void receivingAWorkDoesNotReloadThePage() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                page.navigate("/works?assignment=" + scene.assignment().value());
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate("() => { window.locusMark = 'не перезагружалась'; }");

                page.locator("#problem-" + scene.first().value() + " a").tap();
                page.waitForURL(url -> url.contains("problem=" + scene.first().value()));
                Locator card = page.locator("#card");
                card.locator("button").filter(new Locator.FilterOptions().setHasText("Принять Работу")).waitFor();
                TabletBrowser.shot(page, orientation.name() + "-work-receipt");

                card.locator("label:has(input[name=verdict][value=CORRECT])").tap();
                card.locator("label:has(input[name=status-0][value=NOT_MASTERED])").tap();
                card.locator("button").filter(new Locator.FilterOptions().setHasText("Принять Работу")).tap();
                page.locator("#problem-" + scene.first().value() + " .badge")
                        .filter(new Locator.FilterOptions().setHasText("верно")).first()
                        // В книжной список спрятан за карточкой: состояние ждём в разметке.
                        .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
                TabletBrowser.shot(page, orientation.name() + "-work-received");

                assertThat(page.evaluate("() => window.locusMark")).as(orientation.name())
                        .isEqualTo("не перезагружалась");
                StudentWork work = works.findByAssignment(scene.teacher().id(), scene.assignment()).stream()
                        .filter(one -> one.problem().equals(scene.first()))
                        .findFirst().orElseThrow();
                assertThat(work.verdict()).isEqualTo(Verdict.CORRECT);
                assertThat(work.hasFiles()).as("принята без файла").isFalse();
                assertThat(mastery.findByStudent(scene.teacher().id(), scene.student()).values())
                        .containsExactly(MasteryStatus.NOT_MASTERED);

                card.locator("a").filter(new Locator.FilterOptions().setHasText("Следующая Задача")).tap();
                page.waitForURL(url -> url.contains("problem=" + scene.second().value()));
                card.locator("button").filter(new Locator.FilterOptions().setHasText("Принять Работу")).waitFor();
                assertThat(page.evaluate("() => window.locusMark")).isEqualTo("не перезагружалась");
            }
        }
    }

    /** Итоги участника и отметка Владения на странице Разминки — без перезагрузки. */
    @Test
    void recordingAWarmupDoesNotReloadThePage() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                page.navigate("/warmups/" + scene.warmup().value());
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate("() => { window.locusMark = 'не перезагружалась'; }");

                Locator participant = page.locator("#student-" + scene.student().value());
                participant.locator("label:has(input[name=outcome-0][value=SUCCEEDED])").tap();
                participant.locator("label:has(input[name=outcome-1][value=FAILED])").tap();
                participant.locator("label:has(input[name=status-0][value=MASTERED])").tap();
                TabletBrowser.shot(page, orientation.name() + "-warmup");
                participant.locator("button").filter(new Locator.FilterOptions().setHasText("Сохранить")).tap();
                page.locator("#student-" + scene.student().value() + " summary .marks")
                        .filter(new Locator.FilterOptions().setHasText("не справился")).waitFor();
                TabletBrowser.shot(page, orientation.name() + "-warmup-recorded");

                assertThat(page.evaluate("() => window.locusMark")).as(orientation.name())
                        .isEqualTo("не перезагружалась");
                assertThat(warmups.findOutcomes(scene.teacher().id(), scene.warmup()).get(scene.student()))
                        .isEqualTo(Map.of(scene.first(), WarmupOutcome.SUCCEEDED,
                                scene.second(), WarmupOutcome.FAILED));
                assertThat(mastery.findByStudent(scene.teacher().id(), scene.student()).values())
                        .containsExactly(MasteryStatus.MASTERED);
            }
        }
    }

    /** Кнопки сегментов — вердикт, итоги, ячейки Владения — не меньше 44×44 px. */
    @Test
    void segmentsAreLargeEnough() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                for (String address : List.of(
                        "/works?assignment=" + scene.assignment().value() + "&problem=" + scene.first().value(),
                        "/warmups/" + scene.warmup().value())) {
                    page.navigate(address);
                    assertThat(page.locator(".choices label").count()).as(address).isPositive();

                    assertThat(tooSmall(page, ".choices label, #card .btn, #card button, .picklist a"))
                            .as(orientation.name() + " " + address).isEmpty();
                }
            }
        }
    }

    /** Приём, Работы Ученика, список и страница Разминки не прокручиваются вбок. */
    @Test
    void noPageScrollsSideways() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                Map<String, String> addresses = Map.of(
                        "works", "/works?assignment=" + scene.assignment().value(),
                        "work", "/works?assignment=" + scene.assignment().value()
                                + "&problem=" + scene.first().value(),
                        "student-works", "/works?student=" + scene.student().value(),
                        "warmups", "/warmups",
                        "warmup-card", "/warmups/" + scene.warmup().value());
                addresses.forEach((name, address) -> {
                    page.navigate(address);
                    page.waitForLoadState();
                    TabletBrowser.shot(page, orientation.name() + "-" + name);

                    Object wider = page.evaluate(
                            "() => document.documentElement.scrollWidth > document.documentElement.clientWidth");
                    assertThat(wider).as(orientation.name() + " " + address).isEqualTo(false);
                });
            }
        }
    }

    private record Scene(TestAccounts.Account teacher,
                         StudentId student,
                         ProblemId first,
                         ProblemId second,
                         AssignmentId assignment,
                         WarmupId warmup) {
    }

    private Scene scene() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        TaxonomyNodeId topic = library.topic();
        ProblemId first = library.renderableProblem(topic);
        ProblemId second = library.renderableProblem(topic);
        LocalDate today = LocalDate.now();
        StudentId student = students.create(teacher.id(), TestLibrary.unique("Иванов Пётр"));
        AssignmentId assignment = assignments.create(teacher.id(), student, null, today, today.plusDays(7),
                TheoryScope.NONE, List.of(first, second));
        WarmupId warmup = warmups.create(teacher.id(), today, null, List.of(student), List.of(first, second));
        return new Scene(teacher, student, first, second, assignment, warmup);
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
