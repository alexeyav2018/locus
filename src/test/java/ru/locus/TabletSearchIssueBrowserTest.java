package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.TabletBrowser.Orientation;
import ru.locus.assignment.Assignment;
import ru.locus.assignment.AssignmentRepository;
import ru.locus.problem.ProblemId;
import ru.locus.problem.ProblemRepository;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.Role;

/**
 * Поиск Задач и выдача на каркасе рабочего места в эмуляции планшета
 * (design.md tablet-search-issue, Р6; search-results-right, Р7): поиск
 * по номерам, найденное справа от форм, касание найденного открывает
 * Задачу во всю ширину без перезагрузки и не трогает отметок, «← Назад»
 * возвращает к тому же найденному с той же прокруткой,
 * «Отмечено: N», «Выдать ДЗ» ведёт к форме с отмеченными и выдаёт
 * Ученику, «Провести Разминку» — к форме Разминки; отметки — цель
 * пальцу не меньше 44 px; вбок ничего не прокручивается.
 *
 * Обстановка — своя на каждый сеанс: Учитель, Ученик и две Задачи
 * на одной Теме. Снимки — в {@code target/tablet/}, для глаза.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletSearchIssueBrowserTest extends IntegrationTest {

    /** Наименьшая цель касания (ux-concept.md, §7; {@code --tap} в locus.css). */
    private static final double TAP = 44;

    /** Альбомная меньшего планшета — из признака готовности search-results-right. */
    private static final Orientation SMALL = new Orientation("small-landscape", 1152, 720);

    private static final List<Orientation> BOTH = List.of(TabletBrowser.LANDSCAPE, SMALL, TabletBrowser.PORTRAIT);

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private ProblemRepository problems;

    @Autowired
    private StudentRepository students;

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

    /**
     * Поиск по номерам, отметки, просмотр Задачи без перезагрузки
     * и с сохранёнными отметками, выдача отмеченного Ученику.
     */
    @Test
    void pickingAndViewingKeepTheMarksAndIssueThem() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = searched(TabletBrowser.loggedIn(context, scene.teacher()), scene);
                page.evaluate("() => { window.locusMark = 'не перезагружалась'; }");

                pick(page, scene.first());
                pick(page, scene.second());
                assertThat(page.locator("[data-picked=issue]").textContent()).as(orientation.name())
                        .isEqualTo("Отмечено: 2");
                TabletBrowser.shot(page, orientation.name() + "-search-picked");

                page.locator("#found-" + scene.first().value() + " a").tap();
                page.waitForURL(url -> url.contains("problem=" + scene.first().value()));
                page.locator("#card h2").filter(new Locator.FilterOptions()
                        .setHasText("№ " + scene.firstNumber())).waitFor();
                TabletBrowser.shot(page, orientation.name() + "-search-card");
                assertThat(page.evaluate("() => window.locusMark")).as(orientation.name())
                        .isEqualTo("не перезагружалась");

                // Задача закрыла найденное в любой раскладке, возврат — «← Назад».
                assertThat(page.locator("#found-" + scene.first().value()).isVisible()).as(orientation.name())
                        .isFalse();
                page.locator("#card .to-list a").tap();
                page.locator("#found-" + scene.first().value()).waitFor();
                assertThat(page.locator("#problem-" + scene.first().value()).isChecked()).isTrue();
                assertThat(page.locator("#problem-" + scene.second().value()).isChecked()).isTrue();
                assertThat(page.locator("[data-picked=issue]").textContent()).isEqualTo("Отмечено: 2");
                assertThat(page.evaluate("() => window.locusMark")).as(orientation.name())
                        .isEqualTo("не перезагружалась");

                page.locator("#issue button").filter(new Locator.FilterOptions().setHasText("Выдать ДЗ")).tap();
                page.waitForURL(url -> url.contains("/assignments/new"));
                assertThat(page.locator("input[type=hidden][name=problem]").evaluateAll(
                        "fields => fields.map(f => f.value)"))
                        .asList()
                        .containsExactlyInAnyOrder(String.valueOf(scene.first().value()),
                                String.valueOf(scene.second().value()));
                TabletBrowser.shot(page, orientation.name() + "-assignment-form");

                page.fill("input[name=dueDate]", LocalDate.now().plusDays(7).toString());
                page.selectOption("select[name=student]", String.valueOf(scene.student().value()));
                page.locator("button[type=submit]").filter(new Locator.FilterOptions().setHasText("Выдать")).tap();
                page.waitForURL(url -> !url.contains("/assignments/new"));

                List<Assignment> issued = assignments.find(scene.teacher().id(), scene.student(), null, null, null);
                assertThat(issued).as(orientation.name()).hasSize(1);
                assertThat(issued.get(0).problems()).containsExactlyInAnyOrder(scene.first(), scene.second());
            }
        }
    }

    /**
     * Признак готовности search-results-right в 1152×720: найденное
     * правее форм, в его секции видно не меньше трёх строк; Задача —
     * во всю ширину рабочей области, секции под ней не видны; «← Назад»
     * возвращает те же отметки и ту же прокрутку списка без перезагрузки;
     * полоса выдачи — в секции найденного.
     */
    @Test
    void foundOnTheRightAndTheProblemWholeWidth() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        TaxonomyNodeId topic = library.topic();
        List<ProblemId> found = new ArrayList<>();
        found.add(library.renderableProblem(topic));
        for (int i = 0; i < 9; i++) {
            found.add(library.problem(topic));
        }
        ProblemId opened = found.get(0);
        ProblemId far = found.get(found.size() - 1);
        try (BrowserContext context = tablet.tablet(SMALL)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/problems?node=" + topic.value());
            page.waitForFunction("() => window.up !== undefined");
            page.evaluate("() => { window.locusMark = 'не перезагружалась'; }");
            TabletBrowser.shot(page, SMALL.name() + "-search-found");

            Locator forms = page.locator(".pane--list");
            Locator results = page.locator(".pane--found");
            assertThat(results.boundingBox().x).as("найденное правее форм")
                    .isGreaterThanOrEqualTo(forms.boundingBox().x + forms.boundingBox().width);
            assertThat(results.locator("#issue button").count()).as("полоса выдачи в секции найденного")
                    .isEqualTo(2);
            Object whole = page.evaluate("""
                    () => { const pane = document.querySelector('.pane--found').getBoundingClientRect();
                            const bar = document.querySelector('#issue').getBoundingClientRect();
                            const bottom = Math.min(pane.bottom, bar.top, window.innerHeight);
                            return [...document.querySelectorAll('.pane--found .pickrow')]
                                .map(row => row.getBoundingClientRect())
                                .filter(r => r.top >= pane.top && r.bottom <= bottom).length; }""");
            assertThat(((Number) whole).intValue()).as("строк найденного видно целиком")
                    .isGreaterThanOrEqualTo(3);

            pick(page, opened);
            pick(page, far);
            Locator row = page.locator("#found-" + opened.value() + " a");
            row.scrollIntoViewIfNeeded();
            Object scrolled = page.evaluate("() => document.querySelector('.pane--found').scrollTop");
            assertThat(((Number) scrolled).doubleValue()).as("список прокручен").isPositive();

            row.tap();
            page.waitForURL(url -> url.contains("problem=" + opened.value()));
            page.locator("#card .card-body").waitFor();
            TabletBrowser.shot(page, SMALL.name() + "-search-problem");
            assertThat(page.locator("#card").boundingBox().width).as("Задача во всю ширину рабочей области")
                    .isGreaterThanOrEqualTo(page.locator(".panes").boundingBox().width - 1);
            assertThat(results.isVisible()).as("найденное под Задачей не видно").isFalse();
            assertThat(forms.isVisible()).as("формы под Задачей не видны").isFalse();

            page.locator("#card .to-list a").tap();
            page.locator("#card .card-body").waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.DETACHED));
            results.waitFor();
            assertThat(page.evaluate("() => document.querySelector('.pane--found').scrollTop"))
                    .as("та же прокрутка").isEqualTo(scrolled);
            assertThat(page.locator("#problem-" + opened.value()).isChecked()).isTrue();
            assertThat(page.locator("#problem-" + far.value()).isChecked()).isTrue();
            assertThat(page.locator("[data-picked=issue]").textContent()).isEqualTo("Отмечено: 2");
            assertThat(page.evaluate("() => window.locusMark")).isEqualTo("не перезагружалась");
            assertThat(page.url()).doesNotContain("problem=");
        }
    }

    /**
     * Признак готовности search-issue-bar-overflow (design.md, Р5): кнопки
     * выдачи целиком в окне и над полосой разделов сразу после открытия
     * поиска и после «Отмены» с формы выдачи — в обеих ориентациях
     * и при крупном системном шрифте (корневой 24px, как крупный шрифт
     * Android, раскладывает экран в одну колонку); полоса — одной строкой.
     */
    @Test
    void issueButtonsAreInTheWindowAtOnce() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        TaxonomyNodeId topic = library.topic();
        for (int i = 0; i < 12; i++) {
            library.problem(topic);
        }
        List<Orientation> windows = List.of(TabletBrowser.LANDSCAPE, SMALL, TabletBrowser.PORTRAIT,
                new Orientation("large-font-landscape", 1280, 740),
                new Orientation("large-font-portrait", 800, 1280));
        for (Orientation orientation : windows) {
            try (BrowserContext context = tablet.tablet(orientation)) {
                if (orientation.name().startsWith("large-font")) {
                    context.addInitScript("document.addEventListener('DOMContentLoaded', "
                            + "() => { document.documentElement.style.fontSize = '24px'; })");
                }
                Page page = TabletBrowser.loggedIn(context, teacher);
                page.navigate("/problems?node=" + topic.value());
                page.waitForFunction("() => window.up !== undefined");
                TabletBrowser.shot(page, orientation.name() + "-issue-bar");
                assertIssueButtonsInTheWindow(page, orientation.name() + " после открытия");
                if (!orientation.name().startsWith("large-font")) {
                    Object bar = page.evaluate("""
                            () => { const bar = document.querySelector('#issue').getBoundingClientRect();
                                    const note = document.querySelector('#issue .issue-count').getBoundingClientRect();
                                    const button = document.querySelector('#issue button').getBoundingClientRect();
                                    return [bar.height, Math.abs((note.top + note.bottom) - (button.top + button.bottom)) / 2]; }""");
                    List<?> sizes = (List<?>) bar;
                    assertThat(((Number) sizes.get(0)).doubleValue()).as(orientation.name() + " высота полосы")
                            .isLessThanOrEqualTo(90);
                    assertThat(((Number) sizes.get(1)).doubleValue()).as(orientation.name() + " подпись и кнопки в ряд")
                            .isLessThan(4);
                }

                // Без отметки кнопки неактивны (issue-without-problems): отмечаем одну.
                page.locator(".pickrow label.pick").first().tap();
                page.locator("#issue button").filter(new Locator.FilterOptions().setHasText("Выдать ДЗ")).tap();
                page.waitForURL(url -> url.contains("/assignments/new"));
                page.locator("a.btn").filter(new Locator.FilterOptions().setHasText("Отмена")).tap();
                page.waitForURL(url -> url.contains("/problems"));
                page.locator("#issue button").first().waitFor();
                page.waitForTimeout(300);
                assertIssueButtonsInTheWindow(page, orientation.name() + " после «Отмены»");
            }
        }
    }

    /** Обе кнопки выдачи — целиком в окне и выше полосы разделов, если она внизу. */
    private static void assertIssueButtonsInTheWindow(Page page, String where) {
        Object outside = page.evaluate("""
                () => { const rail = document.querySelector('.rail').getBoundingClientRect();
                        const floor = rail.top > innerHeight / 2 ? rail.top : innerHeight;
                        return [...document.querySelectorAll('#issue button')]
                            .map(b => [b.textContent.trim(), b.getBoundingClientRect()])
                            .filter(([t, r]) => r.top < 0 || r.bottom > floor + 0.5)
                            .map(([t, r]) => t + ' ' + Math.round(r.top) + '..' + Math.round(r.bottom)
                                + ' при низе ' + Math.round(floor)); }""");
        assertThat((List<?>) outside).as(where).isEmpty();
    }

    /**
     * Признак готовности issue-without-problems: без отметок «Выдать ДЗ»
     * и «Провести Разминку» неактивны, с первой отметкой активны, после
     * снятия последней — снова неактивны.
     */
    @Test
    void issueButtonsWaitForAMark() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = searched(TabletBrowser.loggedIn(context, scene.teacher()), scene);
            Locator buttons = page.locator("#issue button");
            assertThat(buttons.count()).isEqualTo(2);
            assertThat(disabled(buttons)).as("ничего не отмечено").containsExactly(true, true);

            pick(page, scene.first());
            assertThat(disabled(buttons)).as("отмечена одна").containsExactly(false, false);

            page.locator("#found-" + scene.first().value() + " label.pick").tap();
            assertThat(page.locator("#problem-" + scene.first().value()).isChecked()).isFalse();
            assertThat(disabled(buttons)).as("отметка снята").containsExactly(true, true);
        }
    }

    private static List<Boolean> disabled(Locator buttons) {
        return buttons.all().stream().map(Locator::isDisabled).toList();
    }

    /** Те же отметки ведут ко второй кнопке — форме Разминки. */
    @Test
    void theSameMarksLeadToAWarmup() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = searched(TabletBrowser.loggedIn(context, scene.teacher()), scene);
                pick(page, scene.second());

                page.locator("#issue button")
                        .filter(new Locator.FilterOptions().setHasText("Провести Разминку")).tap();
                page.waitForURL(url -> url.contains("/warmups/new"));
                // В книжной заголовок — в скрытой левой панели: ждём его в разметке.
                page.locator("h1").filter(new Locator.FilterOptions().setHasText("Новая Разминка"))
                        .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
                assertThat(page.locator("input[type=hidden][name=problem]").evaluateAll(
                        "fields => fields.map(f => f.value)"))
                        .asList()
                        .containsExactly(String.valueOf(scene.second().value()));
                TabletBrowser.shot(page, orientation.name() + "-warmup-form");
            }
        }
    }

    /** Отметки, строки найденного и кнопки выдачи — не меньше 44×44 px. */
    @Test
    void marksAreLargeEnough() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = searched(TabletBrowser.loggedIn(context, scene.teacher()), scene);
                assertThat(page.locator(".pickrow .pick").count()).isEqualTo(2);

                assertThat(tooSmall(page, ".pickrow .pick, .pickrow a, #issue button"))
                        .as(orientation.name()).isEmpty();
            }
        }
    }

    /** Поиск, карточка Задачи и обе формы не прокручиваются вбок. */
    @Test
    void noPageScrollsSideways() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                String picked = "problem=" + scene.first().value() + "&problem=" + scene.second().value();
                Map<String, String> addresses = Map.of(
                        "search", "/problems",
                        "search-found", "/problems?numbers=" + scene.numbers(),
                        "search-chosen", "/problems?numbers=" + scene.numbers()
                                + "&problem=" + scene.first().value(),
                        "assignment-new", "/assignments/new?" + picked,
                        "warmup-new", "/warmups/new?" + picked);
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
                         long firstNumber,
                         ProblemId second,
                         long secondNumber) {

        String numbers() {
            return firstNumber + "," + secondNumber;
        }
    }

    private Scene scene() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        TaxonomyNodeId topic = library.topic();
        ProblemId first = library.renderableProblem(topic);
        ProblemId second = library.renderableProblem(topic);
        StudentId student = students.create(teacher.id(), TestLibrary.unique("Иванов Пётр"));
        return new Scene(teacher, student,
                first, problems.findById(first).orElseThrow().number(),
                second, problems.findById(second).orElseThrow().number());
    }

    /**
     * Сценарий «Оставленное состояние переживает поиск и выбор Задачи»
     * (search-blocks-remember): учитель свернул номера и раскрыл условия,
     * которые сервер после поиска сворачивает, — после поиска, Задачи,
     * «← Назад» и перезагрузки оба блока такие, какими он их оставил.
     */
    @Test
    void searchBlocksKeepWhatTheTeacherLeft() {
        Scene scene = scene();
        TaxonomyNodeId topic = problems.findById(scene.first()).orElseThrow().topics().get(0);
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/problems?node=" + topic.value());
            page.waitForFunction("() => window.up !== undefined");
            Locator numbers = page.locator("details[data-remember=search-numbers]");
            Locator conditions = page.locator("details[data-remember=search-conditions]");
            assertThat(isOpen(numbers)).as("номера без запомненного — раскрыты").isTrue();
            assertThat(isOpen(conditions)).as("условия после поиска — свёрнуты сервером").isFalse();

            numbers.locator("summary").tap();
            conditions.locator("summary").tap();
            assertThat(isOpen(numbers)).isFalse();
            assertThat(isOpen(conditions)).isTrue();

            // Unpoly заменит панели новым куском: ждём, пока прежний блок уйдёт.
            numbers.evaluate("block => { block.dataset.stale = 'да'; }");
            conditions.locator("button[type=submit]").tap();
            page.waitForFunction("() => !document.querySelector('[data-remember=search-numbers]').dataset.stale");
            page.locator("#found-" + scene.first().value()).waitFor();
            assertThat(isOpen(numbers)).as("после поиска").isFalse();
            assertThat(isOpen(conditions)).as("после поиска").isTrue();

            page.locator("#found-" + scene.first().value() + " a").tap();
            page.waitForURL(url -> url.contains("problem=" + scene.first().value()));
            page.locator("#card .to-list a").tap();
            page.locator("#found-" + scene.first().value()).waitFor();
            assertThat(isOpen(numbers)).as("после Задачи").isFalse();
            assertThat(isOpen(conditions)).as("после Задачи").isTrue();

            page.reload();
            page.waitForFunction("() => window.up !== undefined");
            assertThat(isOpen(numbers)).as("после перезагрузки").isFalse();
            assertThat(isOpen(conditions)).as("после перезагрузки").isTrue();
            TabletBrowser.shot(page, "landscape-search-blocks-remembered");
        }
    }

    private static boolean isOpen(Locator block) {
        return (Boolean) block.evaluate("block => block.open");
    }

    /** Поиск по номерам обеих Задач формой «Номера Задач», как человек. */
    private static Page searched(Page page, Scene scene) {
        page.navigate("/problems");
        page.waitForFunction("() => window.up !== undefined");
        page.fill(".search-numbers textarea[name=numbers]", scene.firstNumber() + ", " + scene.secondNumber());
        page.locator(".search-numbers button[type=submit]").tap();
        // Без условий список показывает всю библиотеку, и строки обеих Задач
        // в нём уже есть: ждём, пока Unpoly заменит его найденным по номерам.
        page.waitForURL(url -> url.contains("numbers="));
        page.waitForFunction("() => document.querySelectorAll('.pickrow').length === 2");
        page.locator("#found-" + scene.first().value()).waitFor();
        page.locator("#found-" + scene.second().value()).waitFor();
        return page;
    }

    /** Касание отметки — по всей метке, а не по самой галочке. */
    private static void pick(Page page, ProblemId problem) {
        page.locator("#found-" + problem.value() + " label.pick").tap();
        assertThat(page.locator("#problem-" + problem.value()).isChecked()).isTrue();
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
