package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.TabletBrowser.Orientation;
import ru.locus.lesson.LessonId;
import ru.locus.lesson.LessonRepository;
import ru.locus.lesson.LessonTiming;
import ru.locus.student.StudentRepository;
import ru.locus.user.Role;

/**
 * Расписание на каркасе рабочего места в эмуляции планшета
 * (design.md tablet-schedule): касание Встречи в неделе открывает её
 * карточку, перенос на другой день недели сразу виден в неделе слева,
 * отмена — пометкой, навигация недель и «+ Занятие» — всё без перезагрузки
 * страницы; цели касания не меньше 44 px; вбок ничего не прокручивается.
 *
 * Часы сервера стоят на вторнике 27.10.2026 в полдень ({@link TestClock}),
 * обстановка — своя на каждый сеанс: Учитель и еженедельное Занятие
 * с Учеником по вторникам в 17:00. Снимки — в {@code target/tablet/}.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletScheduleBrowserTest extends IntegrationTest {

    /** Наименьшая цель касания (ux-concept.md, §7; {@code --tap} в locus.css). */
    private static final double TAP = 44;

    private static final List<Orientation> BOTH = List.of(TabletBrowser.LANDSCAPE, TabletBrowser.PORTRAIT);

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 26);
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 27);
    private static final LocalDate THURSDAY = LocalDate.of(2026, 10, 29);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 11, 2);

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
    private LessonRepository lessons;

    @Autowired
    private TestClock clock;

    private TabletBrowser tablet;

    @BeforeAll
    void startTheTablet() {
        tablet = TabletBrowser.start(port);
    }

    @AfterAll
    void stopTheTablet() {
        tablet.close();
    }

    @BeforeEach
    void tuesdayNoon() {
        Instant noon = LocalDateTime.of(TODAY, LocalTime.NOON).atZone(clock.getZone()).toInstant();
        clock.shift(Duration.between(Instant.now(), noon));
    }

    @AfterEach
    void resetTheClock() {
        clock.reset();
    }

    /**
     * Альбомная: касание Встречи — карточка справа; перенос на четверг —
     * неделя слева та же и показывает Встречу в четверге, а во вторнике —
     * «перенесена на»; всё без перезагрузки.
     */
    @Test
    void movingAMeetingUpdatesTheWeekWithoutReload() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/schedule?week=" + MONDAY);
            page.waitForFunction("() => window.up !== undefined");
            page.evaluate(MARK);

            pick(page, scene, TODAY).tap();
            page.waitForURL(url -> url.contains("/meetings/" + TODAY));
            Locator card = page.locator("#card");
            card.locator("h1").filter(new Locator.FilterOptions().setHasText("Встреча: " + scene.name())).waitFor();
            assertThat(pick(page, scene, TODAY).getAttribute("aria-current")).isEqualTo("page");
            TabletBrowser.shot(page, "landscape-meeting-card");

            card.locator("summary").filter(new Locator.FilterOptions().setHasText("Перенести")).tap();
            card.locator("input[name=movedDate]").fill(THURSDAY.toString());
            card.locator("input[name=start]").fill("18:00");
            card.locator("button").filter(new Locator.FilterOptions().setHasText("Перенести")).tap();

            page.locator("#day-" + THURSDAY + " .picklist")
                    .filter(new Locator.FilterOptions().setHasText(scene.name())).waitFor();
            page.locator("#day-" + TODAY + " .picklist")
                    .filter(new Locator.FilterOptions().setHasText("перенесена на 29.10 18:00")).waitFor();
            card.locator("p").filter(new Locator.FilterOptions().setHasText("Перенесена на 29.10.2026")).waitFor();
            assertThat(page.locator(".pane--list .lead").textContent()).contains("26.10.2026 — 01.11.2026");
            TabletBrowser.shot(page, "landscape-meeting-moved");

            assertThat(page.evaluate(READ_MARK)).isEqualTo(UNCHANGED);
        }
    }

    /** Книжная: отмена Встречи — пометка «отменена» в неделе, без перезагрузки. */
    @Test
    void cancellingAMeetingMarksItInTheWeek() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.PORTRAIT)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/schedule?week=" + MONDAY);
            page.waitForFunction("() => window.up !== undefined");
            page.evaluate(MARK);

            pick(page, scene, TODAY).tap();
            Locator card = page.locator("#card");
            card.locator("h1").filter(new Locator.FilterOptions().setHasText("Встреча: " + scene.name())).waitFor();
            assertThat(page.locator(".pane--list").isVisible()).as("в книжной видна одна карточка").isFalse();

            card.locator("summary").filter(new Locator.FilterOptions().setHasText("Отменить")).tap();
            card.locator("button").filter(new Locator.FilterOptions().setHasText("Отменить Встречу")).tap();
            card.locator(".badge").filter(new Locator.FilterOptions().setHasText("отменена")).waitFor();
            // В книжной неделя спрятана за карточкой: пометку ждём в разметке.
            page.locator("#day-" + TODAY + " .meeting--cancelled")
                    .filter(new Locator.FilterOptions().setHasText(scene.name()))
                    .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
            TabletBrowser.shot(page, "portrait-meeting-cancelled");

            card.locator(".to-list a").tap();
            page.locator(".pane--list").waitFor();
            assertThat(page.locator(".pane--list .lead").textContent()).contains("26.10.2026 — 01.11.2026");
            TabletBrowser.shot(page, "portrait-week-cancelled");

            assertThat(page.evaluate(READ_MARK)).isEqualTo(UNCHANGED);
        }
    }

    /** Навигация недель и «+ Занятие» — без перезагрузки, в обеих ориентациях. */
    @Test
    void weekNavigationAndNewLessonDoNotReloadThePage() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                page.navigate("/schedule?week=" + MONDAY);
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);

                page.locator(".weeknav a").filter(new Locator.FilterOptions().setHasText("Следующая")).tap();
                page.waitForURL(url -> url.contains("week=" + NEXT_MONDAY));
                page.locator(".pane--list .lead")
                        .filter(new Locator.FilterOptions().setHasText("02.11.2026 — 08.11.2026")).waitFor();
                assertThat(page.locator("#day-" + NEXT_MONDAY.plusDays(1) + " .picklist").textContent())
                        .as(orientation.name()).contains(scene.name());

                page.locator("#day-" + NEXT_MONDAY.plusDays(2) + " .day-head a").tap();
                page.waitForURL(url -> url.contains("/schedule/lessons/new"));
                Locator card = page.locator("#card");
                card.locator("h1").filter(new Locator.FilterOptions().setHasText("Новое Занятие")).waitFor();
                TabletBrowser.shot(page, orientation.name() + "-lesson-form");

                assertThat(page.evaluate(READ_MARK)).as(orientation.name()).isEqualTo(UNCHANGED);
            }
        }
    }

    /** Строки недели, навигация, «+ Занятие», кнопки карточек — не меньше 44×44 px. */
    @Test
    void targetsAreLargeEnough() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                for (String address : scene.addresses().values()) {
                    page.navigate(address);
                    page.waitForLoadState();
                    assertThat(tooSmall(page,
                            ".picklist a, .weeknav a, .day-head .btn, .to-list a, #card .btn, #card summary"))
                            .as(orientation.name() + " " + address).isEmpty();
                }
            }
        }
    }

    /** Неделя, Встреча, Занятие и форма не прокручиваются вбок. */
    @Test
    void noPageScrollsSideways() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                scene.addresses().forEach((name, address) -> {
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

    private record Scene(TestAccounts.Account teacher, String name, LessonId lesson) {

        Map<String, String> addresses() {
            String week = "?week=" + MONDAY;
            Map<String, String> addresses = new LinkedHashMap<>();
            addresses.put("schedule-week", "/schedule" + week);
            addresses.put("schedule-meeting", "/schedule/lessons/" + lesson.value() + "/meetings/" + TODAY + week);
            addresses.put("schedule-lesson", "/schedule/lessons/" + lesson.value() + week);
            addresses.put("schedule-form", "/schedule/lessons/new?date=" + THURSDAY + "&week=" + MONDAY);
            return addresses;
        }
    }

    private Scene scene() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        String name = TestLibrary.unique("Петров Иван");
        LessonId lesson = lessons.create(teacher.id(), students.create(teacher.id(), name),
                LessonTiming.weekly(LocalDate.of(2026, 10, 6), null, LocalTime.of(17, 0), 60));
        return new Scene(teacher, name, lesson);
    }

    /** Строка недели, ведущая на Встречу Занятия обстановки с плановой датой {@code planned}. */
    private static Locator pick(Page page, Scene scene, LocalDate planned) {
        return page.locator(".pane--list .meeting:not(.meeting--away) a[href*='/schedule/lessons/"
                + scene.lesson().value() + "/meetings/" + planned + "']");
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
