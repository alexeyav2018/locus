package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.TabletBrowser.Orientation;
import ru.locus.student.GroupId;
import ru.locus.student.GroupRepository;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.user.Role;

/**
 * Ученики, Владение и Группы на каркасе рабочего места в эмуляции планшета
 * (design.md tablet-student-mastery): касание Ученика открывает карточку,
 * переключатель «Владение» и касание другого Ученика — его Владение,
 * «Следующий Ученик» перебирает класс, переименование сразу видно
 * в строке списка, Группа открывается из списка — всё без перезагрузки
 * страницы; цели касания не меньше 44 px; вбок ничего не прокручивается.
 *
 * Обстановка — своя на каждый сеанс: Учитель, два Ученика с именами,
 * идущими по алфавиту (список упорядочен по имени), и Группа из обоих.
 * Снимки — в {@code target/tablet/}, для глаза.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletStudentMasteryBrowserTest extends IntegrationTest {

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
    private StudentRepository students;

    @Autowired
    private GroupRepository groups;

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
     * Альбомная: касание Ученика — карточка; «Владение» — его Владение;
     * касание другого Ученика в списке — Владение того, без перезагрузки.
     */
    @Test
    void choosingStudentsAndTheirMasteryDoesNotReloadThePage() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/students");
            page.waitForFunction("() => window.up !== undefined");
            page.evaluate(MARK);

            page.locator("#student-" + scene.first().value() + " a").tap();
            page.waitForURL(url -> url.contains("/students/" + scene.first().value()));
            Locator card = page.locator("#card");
            card.locator("h1").filter(new Locator.FilterOptions().setHasText(scene.firstName())).waitFor();
            TabletBrowser.shot(page, "landscape-student-card");

            card.locator(".views a").filter(new Locator.FilterOptions().setHasText("Владение")).tap();
            page.waitForURL(url -> url.contains("/mastery?student=" + scene.first().value()));
            card.locator("h1").filter(new Locator.FilterOptions().setHasText("Владение — " + scene.firstName()))
                    .waitFor();

            page.locator("#student-" + scene.second().value() + " a").tap();
            page.waitForURL(url -> url.contains("/mastery?student=" + scene.second().value()));
            card.locator("h1").filter(new Locator.FilterOptions().setHasText("Владение — " + scene.secondName()))
                    .waitFor();
            TabletBrowser.shot(page, "landscape-student-mastery");

            assertThat(page.evaluate(READ_MARK)).isEqualTo(UNCHANGED);
        }
    }

    /** Книжная: «Следующий Ученик» на карточке и на Владении — без перезагрузки. */
    @Test
    void nextStudentWorksInPortrait() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.PORTRAIT)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/students");
            page.waitForFunction("() => window.up !== undefined");
            page.evaluate(MARK);

            page.locator("#student-" + scene.first().value() + " a").tap();
            Locator card = page.locator("#card");
            card.locator("h1").filter(new Locator.FilterOptions().setHasText(scene.firstName())).waitFor();
            assertThat(page.locator(".pane--list").isVisible()).as("в книжной видна одна карточка").isFalse();

            card.locator(".next a").tap();
            page.waitForURL(url -> url.contains("/students/" + scene.second().value()));
            card.locator("h1").filter(new Locator.FilterOptions().setHasText(scene.secondName())).waitFor();
            TabletBrowser.shot(page, "portrait-student-next");

            card.locator(".to-list a").tap();
            page.locator(".pane--list").waitFor();
            page.locator("#student-" + scene.first().value() + " a").tap();
            card.locator(".views a").filter(new Locator.FilterOptions().setHasText("Владение")).tap();
            card.locator("h1").filter(new Locator.FilterOptions().setHasText("Владение — " + scene.firstName()))
                    .waitFor();
            card.locator(".next a").tap();
            page.waitForURL(url -> url.contains("/mastery?student=" + scene.second().value()));
            card.locator("h1").filter(new Locator.FilterOptions().setHasText("Владение — " + scene.secondName()))
                    .waitFor();
            TabletBrowser.shot(page, "portrait-mastery-next");

            assertThat(page.evaluate(READ_MARK)).isEqualTo(UNCHANGED);
        }
    }

    /** Переименование на карточке сразу меняет строку списка — без перезагрузки. */
    @Test
    void renamingUpdatesTheListRow() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                page.navigate("/students/" + scene.first().value());
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);

                Locator card = page.locator("#card");
                card.locator("summary").filter(new Locator.FilterOptions().setHasText("Изменить имя")).tap();
                String renamed = TestLibrary.unique("Аксёнова Вера");
                card.locator("input[name=name]").fill(renamed);
                card.locator("button").filter(new Locator.FilterOptions().setHasText("Переименовать")).tap();
                page.locator("#student-" + scene.first().value() + " .picklist-title")
                        .filter(new Locator.FilterOptions().setHasText(renamed))
                        // В книжной список спрятан за карточкой: строку ждём в разметке.
                        .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
                card.locator("h1").filter(new Locator.FilterOptions().setHasText(renamed)).waitFor();

                assertThat(page.evaluate(READ_MARK)).as(orientation.name()).isEqualTo(UNCHANGED);
                assertThat(students.findById(scene.teacher().id(), scene.first()).orElseThrow().name())
                        .isEqualTo(renamed);
            }
        }
    }

    /** Касание Группы в списке открывает её карточку с составом — без перезагрузки. */
    @Test
    void choosingAGroupDoesNotReloadThePage() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                page.navigate("/groups");
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);

                page.locator("#group-" + scene.group().value() + " a").tap();
                page.waitForURL(url -> url.contains("/groups/" + scene.group().value()));
                Locator card = page.locator("#card");
                card.locator(".picklist-title").filter(new Locator.FilterOptions().setHasText(scene.secondName()))
                        .waitFor();
                TabletBrowser.shot(page, orientation.name() + "-group-card");

                assertThat(page.evaluate(READ_MARK)).as(orientation.name()).isEqualTo(UNCHANGED);
            }
        }
    }

    /** Строки списков, переключатель вида, кнопки карточек — не меньше 44×44 px. */
    @Test
    void targetsAreLargeEnough() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                for (String address : List.of(
                        "/students",
                        "/students/" + scene.first().value(),
                        "/mastery?student=" + scene.first().value(),
                        "/groups",
                        "/groups/" + scene.group().value())) {
                    page.navigate(address);
                    page.waitForLoadState();
                    assertThat(tooSmall(page, ".picklist a, .views a, .next a, .to-list a, #card .btn, #card summary"))
                            .as(orientation.name() + " " + address).isEmpty();
                }
            }
        }
    }

    /**
     * Медленный ответ на выбор Ученика (panes-slide-on-select, design.md Р3):
     * полоса загрузки Unpoly закреплена вверху окна, а панели стоят на месте
     * и прежней ширины, пока ответ не пришёл. Ответ держится перехватом
     * маршрута, пока полоса не показана и не выросла, затем отпускается.
     */
    @Test
    void aSlowAnswerDoesNotMoveThePanes() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/students");
            page.waitForFunction("() => window.up !== undefined");
            Object before = page.evaluate(PANES_BOX);

            AtomicReference<Route> held = new AtomicReference<>();
            page.route("**/students/" + scene.first().value(), held::set);
            page.locator("#student-" + scene.first().value() + " a").tap();
            page.locator("up-progress-bar").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
            page.waitForFunction("() => document.querySelector('up-progress-bar').getBoundingClientRect().width > 50");
            TabletBrowser.shot(page, "landscape-students-waiting");

            assertThat(held.get()).as("ответ задержан").isNotNull();
            assertThat(page.evaluate("() => getComputedStyle(document.querySelector('up-progress-bar')).position"))
                    .as("полоса загрузки закреплена").isEqualTo("fixed");
            assertThat(page.evaluate("() => document.querySelector('up-progress-bar').getBoundingClientRect().top"))
                    .as("полоса загрузки у верхнего края").isEqualTo(0);
            assertThat(page.evaluate(PANES_BOX)).as("панели на месте и прежней ширины").isEqualTo(before);

            held.get().resume();
            page.locator("#card h1").filter(new Locator.FilterOptions().setHasText(scene.firstName())).waitFor();
            assertThat(page.evaluate(PANES_BOX)).as("после ответа панели на месте").isEqualTo(before);
        }
    }

    /** Положение и ширина {@code .panes}, округлённые до пикселя. */
    private static final String PANES_BOX = """
            () => { const r = document.querySelector('.panes').getBoundingClientRect();
                    return [Math.round(r.left), Math.round(r.width)]; }
            """;

    /** Список, карточка, Владение и Группы не прокручиваются вбок. */
    @Test
    void noPageScrollsSideways() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                Map<String, String> addresses = new LinkedHashMap<>();
                addresses.put("students", "/students");
                addresses.put("students-withdrawn", "/students?withdrawn=true");
                addresses.put("student-card", "/students/" + scene.first().value());
                addresses.put("mastery", "/mastery?student=" + scene.first().value());
                addresses.put("groups", "/groups");
                addresses.put("group-card", "/groups/" + scene.group().value());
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
                         StudentId first,
                         String firstName,
                         StudentId second,
                         String secondName,
                         GroupId group) {
    }

    private Scene scene() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        String firstName = TestLibrary.unique("Иванов Пётр");
        String secondName = TestLibrary.unique("Смирнова Анна");
        StudentId first = students.create(teacher.id(), firstName);
        StudentId second = students.create(teacher.id(), secondName);
        GroupId group = groups.create(teacher.id(), TestLibrary.unique("9Б"));
        groups.setMembers(teacher.id(), group, List.of(first, second));
        return new Scene(teacher, first, firstName, second, secondName, group);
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
