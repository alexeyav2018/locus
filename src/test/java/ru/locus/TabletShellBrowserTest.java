package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.TabletBrowser.Orientation;
import ru.locus.assignment.AssignmentId;
import ru.locus.assignment.AssignmentRepository;
import ru.locus.assignment.TheoryScope;
import ru.locus.problem.ProblemId;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.user.Role;

/**
 * Каркас рабочего места в эмуляции планшета (design.md tablet-shell, Р8):
 * то, чего тесты разметки не видят, — где оказалась полоса, нет ли
 * горизонтальной прокрутки, хватает ли пальцу цели, меняется ли карточка
 * без перезагрузки и работает ли {@code locus.js} в подменённой карточке.
 *
 * Обстановка — как у тестов экранов: Учитель, два его Ученика, Задача
 * с настоящим PDF условия и по Заданию на каждого; вход формой в браузере.
 * Снимки — в {@code target/tablet/}, для глаза.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletShellBrowserTest extends IntegrationTest {

    /** Наименьшая цель касания (ux-concept.md, §7; {@code --tap} в locus.css). */
    private static final double TAP = 44;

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

    private TabletBrowser tablet;
    private TestAccounts.Account teacher;
    private ProblemId problem;
    private AssignmentId first;
    private AssignmentId second;
    private String secondName;

    @BeforeAll
    void startTheTablet() {
        tablet = TabletBrowser.start(port);
    }

    @AfterAll
    void stopTheTablet() {
        tablet.close();
    }

    @BeforeEach
    void setTheScene() {
        teacher = accounts.settled(Role.TEACHER);
        problem = library.renderableProblem(library.topic());
        LocalDate today = LocalDate.now();
        StudentId one = students.create(teacher.id(), TestLibrary.unique("Иванов Пётр"));
        secondName = TestLibrary.unique("Петрова Анна");
        StudentId two = students.create(teacher.id(), secondName);
        first = assignments.create(teacher.id(), one, null, today, today.plusDays(7), TheoryScope.NONE,
                List.of(problem));
        second = assignments.create(teacher.id(), two, null, today, today.plusDays(8), TheoryScope.NONE,
                List.of(problem));
    }

    /** Полоса разделов — слева в альбомной, внизу во всю ширину в книжной. */
    @Test
    void railIsOnTheLeftInLandscapeAndAtTheBottomInPortrait() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments");
            BoundingBox rail = page.locator("nav.rail").boundingBox();
            TabletBrowser.shot(page, "landscape-assignments");

            assertThat(rail.x).as("полоса у левого края").isLessThan(1);
            assertThat(rail.width).as("полоса узкая").isLessThan(TabletBrowser.LANDSCAPE.width() / 4.0);
            assertThat(rail.height).as("полоса во всю высоту")
                    .isGreaterThanOrEqualTo(TabletBrowser.LANDSCAPE.height() - 1);
        }
        try (BrowserContext context = tablet.tablet(TabletBrowser.PORTRAIT)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments");
            BoundingBox rail = page.locator("nav.rail").boundingBox();
            TabletBrowser.shot(page, "portrait-assignments");

            assertThat(rail.width).as("полоса во всю ширину")
                    .isGreaterThanOrEqualTo(TabletBrowser.PORTRAIT.width() - 1);
            assertThat(rail.y + rail.height).as("полоса у нижнего края")
                    .isCloseTo(TabletBrowser.PORTRAIT.height(), org.assertj.core.data.Offset.offset(1.0));
        }
    }

    /** Сводка, Задание и показ условия не прокручиваются вбок ни в одной ориентации. */
    @Test
    void noPageScrollsSideways() {
        for (Orientation orientation : List.of(TabletBrowser.LANDSCAPE, TabletBrowser.PORTRAIT)) {
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, teacher);
                Map<String, String> addresses = Map.of(
                        "assignments", "/assignments",
                        "assignment", "/assignments/" + first.value(),
                        "show", "/problems/" + problem.value() + "/show");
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

    /**
     * Признак готовности show-trim-fit в 1152×720: показ обрезает белые
     * поля листа и увеличивает не сверх предела. Короткое условие вверху
     * A4 (как пример № 60, ≈173×106 пт) — картинка около половины ширины
     * экрана и не растянута сверх своего размера; условие во весь лист —
     * во весь экран по высоте, без прокрутки.
     */
    @Test
    void theShowTrimsTheMarginsAndEnlargesUpToTheLimit() {
        Orientation small = new Orientation("small-landscape", 1152, 720);
        ProblemId shortOne = library.problemWithCondition(library.topic(),
                TestLibrary.a4WithBlock(60, 50, 173, 106));
        ProblemId longOne = library.problemWithCondition(library.topic(),
                TestLibrary.a4WithBlock(40, 40, 515, 760));
        try (BrowserContext context = tablet.tablet(small)) {
            Page page = TabletBrowser.loggedIn(context, teacher);

            page.navigate("/problems/" + shortOne.value() + "/show");
            Map<String, Double> shortImage = shownImage(page);
            TabletBrowser.shot(page, "show-short");

            assertThat(shortImage.get("width")).as("короткое условие — около половины ширины экрана")
                    .isBetween(small.width() * 0.4, small.width() * 0.65);
            assertThat(shortImage.get("width")).as("не растянуто сверх предела")
                    .isLessThanOrEqualTo(shortImage.get("natural") + 1);

            page.navigate("/problems/" + longOne.value() + "/show");
            Map<String, Double> longImage = shownImage(page);
            TabletBrowser.shot(page, "show-long");

            assertThat(longImage.get("height")).as("длинное условие — во всю высоту показа")
                    .isGreaterThan(small.height() * 0.75);
            assertThat(longImage.get("bottom")).as("и целиком на экране")
                    .isLessThanOrEqualTo((double) small.height());
            assertThat(page.evaluate("() => document.documentElement.scrollHeight"
                    + " > document.documentElement.clientHeight"))
                    .as("без прокрутки").isEqualTo(false);
        }
    }

    /** Размеры первой картинки показа после её загрузки, в пикселях CSS. */
    @SuppressWarnings("unchecked")
    private static Map<String, Double> shownImage(Page page) {
        page.waitForFunction("() => { const i = document.querySelector('.show-page img');"
                + " return i && i.complete && i.naturalWidth > 0; }");
        Map<String, Object> raw = (Map<String, Object>) page.evaluate("() => {"
                + " const i = document.querySelector('.show-page img');"
                + " const r = i.getBoundingClientRect();"
                + " return {width: r.width, height: r.height, bottom: r.bottom, natural: i.naturalWidth}; }");
        Map<String, Double> sizes = new java.util.HashMap<>();
        raw.forEach((key, value) -> sizes.put(key, ((Number) value).doubleValue()));
        return sizes;
    }

    /** Пункты полосы, строки списка и кнопки карточки — не меньше 44×44 px. */
    @Test
    void tapTargetsAreLargeEnough() {
        for (Orientation orientation : List.of(TabletBrowser.LANDSCAPE, TabletBrowser.PORTRAIT)) {
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, teacher);
                for (String address : List.of("/assignments", "/assignments/" + first.value())) {
                    page.navigate(address);
                    List<String> small = tooSmall(page,
                            ".rail a, .rail button, .picklist a, #card .btn, #card button, #card summary, .to-list a");

                    assertThat(small).as(orientation.name() + " " + address).isEmpty();
                }
            }
        }
    }

    /** Касание Задания меняет карточку и адрес, страница не перезагружается. */
    @Test
    void tappingAnAssignmentReplacesTheCardWithoutReload() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments/" + first.value());
            page.waitForFunction("() => window.up !== undefined");
            page.evaluate("() => { window.locusMark = 'не перезагружалась'; }");

            page.locator("#assignment-" + second.value() + " a").tap();
            page.waitForURL(url -> url.contains("/assignments/" + second.value()));
            page.locator("#card h1").filter(new Locator.FilterOptions().setHasText(secondName)).waitFor();

            assertThat(page.evaluate("() => window.locusMark")).isEqualTo("не перезагружалась");
            assertThat(page.locator("#assignment-" + second.value() + " a").getAttribute("aria-current"))
                    .isEqualTo("page");
        }
    }

    /**
     * Подтверждение удаления срабатывает и в карточке, вставленной Unpoly:
     * {@code locus.js} подключён к подменённому фрагменту (design.md, Р5).
     */
    @Test
    void deletionAsksForConfirmationInAReplacedCard() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments/" + first.value());
            page.waitForFunction("() => window.up !== undefined");
            page.locator("#assignment-" + second.value() + " a").tap();
            page.locator("#card h1").filter(new Locator.FilterOptions().setHasText(secondName)).waitFor();

            List<String> asked = new ArrayList<>();
            page.onDialog(dialog -> {
                asked.add(dialog.message());
                dialog.dismiss();
            });
            page.locator("#card summary").filter(new Locator.FilterOptions().setHasText("Удаление")).tap();
            page.locator("#card button").filter(new Locator.FilterOptions().setHasText("Удалить Задание")).tap();
            page.waitForTimeout(500);

            assertThat(asked).singleElement().asString().contains("необратимо");
            assertThat(assignments.findById(teacher.id(), second)).as("отказ в подтверждении — Задание на месте")
                    .isPresent();
            assertThat(page.url()).contains("/assignments/" + second.value());
        }
    }

    /**
     * Согласие на удаление в карточке рабочего места — ровно один вопрос
     * со словами кнопки: атрибут Локуса Unpoly не читает и второго вопроса
     * не задаёт (interface-navigation, изменение {@code double-confirm}).
     */
    @Test
    void deletionAsksOnlyOnceWhenAccepted() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments/" + first.value());
            page.waitForFunction("() => window.up !== undefined");
            page.locator("#assignment-" + second.value() + " a").tap();
            page.locator("#card h1").filter(new Locator.FilterOptions().setHasText(secondName)).waitFor();

            List<String> asked = new ArrayList<>();
            page.onDialog(dialog -> {
                asked.add(dialog.message());
                dialog.accept();
            });
            page.locator("#card summary").filter(new Locator.FilterOptions().setHasText("Удаление")).tap();
            page.locator("#card button").filter(new Locator.FilterOptions().setHasText("Удалить Задание")).tap();
            page.locator("#assignment-" + second.value()).waitFor(
                    new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED));
            page.waitForTimeout(500);

            assertThat(asked).singleElement().asString().contains("«Удалить Задание»").contains("необратимо");
            assertThat(assignments.findById(teacher.id(), second)).as("согласие — Задание удалено").isEmpty();
        }
    }

    /** Без скрипта та же ссылка ведёт на полную страницу Задания. */
    @Test
    void withoutScriptTheLinkLeadsToTheFullPage() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE, false)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments/" + first.value());

            page.locator("#assignment-" + second.value() + " a").click();
            page.waitForURL(url -> url.contains("/assignments/" + second.value()));

            assertThat(page.locator("nav.rail").count()).isEqualTo(1);
            assertThat(page.locator("#card h1").textContent()).contains(secondName);
            assertThat(page.locator("#assignment-" + first.value()).count()).as("список на месте").isEqualTo(1);
        }
    }

    /** В книжной — одна панель: карточка с «К списку», по ней — список. */
    @Test
    void portraitShowsOnePaneWithBackToList() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.PORTRAIT)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments/" + first.value());

            assertThat(page.locator(".pane--list").isVisible()).as("список скрыт").isFalse();
            assertThat(page.locator("#card .card-body").isVisible()).isTrue();
            Locator back = page.locator(".to-list a");
            assertThat(back.isVisible()).isTrue();

            back.tap();
            page.locator(".pane--list").waitFor();
            assertThat(page.locator("#assignment-" + second.value()).isVisible()).isTrue();
            TabletBrowser.shot(page, "portrait-back-to-list");
        }
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments/" + first.value());

            assertThat(page.locator(".pane--list").isVisible()).as("в альбомной обе панели").isTrue();
            assertThat(page.locator(".to-list a").isVisible()).as("«К списку» не нужен").isFalse();
        }
    }

    /**
     * Прокрутка полосы разделов и левой панели у их края не уходит странице
     * (rail-scroll-chaining, design.md Р3). Окно ниже обычного, чтобы полоса
     * не помещалась; страница и список удлинены вставкой, чтобы им было куда
     * прокручиваться при любом наборе данных. Область долистывается до конца,
     * колесо над ней листает дальше — прокрутка страницы прежняя.
     */
    @Test
    void scrollingTheRailOrTheListAtItsEdgeDoesNotScrollThePage() {
        try (BrowserContext context = tablet.tablet(new Orientation("landscape-low", 1280, 600))) {
            Page page = TabletBrowser.loggedIn(context, teacher);
            page.navigate("/assignments/" + first.value());
            page.evaluate("""
                    () => {
                        const tall = () => Object.assign(document.createElement('div'), {style: 'height: 3000px'});
                        document.querySelector('#card').append(tall());
                        document.querySelector('.pane--list').append(tall());
                    }""");

            for (String area : List.of("nav.rail", ".pane--list")) {
                page.evaluate("() => window.scrollTo(0, 0)");
                Object scrollable = page.evaluate(
                        "s => { const e = document.querySelector(s); return e.scrollHeight > e.clientHeight; }", area);
                assertThat(scrollable).as(area + " прокручивается сама").isEqualTo(true);
                page.evaluate("s => { const e = document.querySelector(s); e.scrollTop = e.scrollHeight; }", area);

                BoundingBox box = page.locator(area).boundingBox();
                page.mouse().move(box.x + box.width / 2, box.y + Math.min(box.height, 600) / 2);
                page.mouse().wheel(0, 600);
                page.waitForTimeout(500);

                assertThat(page.evaluate("() => window.scrollY")).as(area + ": страница не прокрутилась")
                        .isEqualTo(0);
            }
            TabletBrowser.shot(page, "landscape-low-rail-scrolled");
        }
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
