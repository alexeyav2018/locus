package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.TabletBrowser.Orientation;
import ru.locus.problem.ProblemId;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.taxonomy.TaxonomyRepository;
import ru.locus.theory.TheoryMaterialId;
import ru.locus.user.Role;

/**
 * Оставшиеся страницы Учителя на каркасе рабочего места в эмуляции
 * планшета (design.md tablet-rest, Р8): главная, рубрикатор, страница
 * Задачи и теории, просмотр файла, Помощник и словари — с полосой и без
 * прокрутки вбок; касание узла дерева меняет только карточку; «Главная»
 * открывается без перезагрузки, «Помощник» — полной загрузкой (Р5).
 * Снимки — в {@code target/tablet/}.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletRestBrowserTest extends IntegrationTest {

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
    private TaxonomyRepository nodes;

    private TabletBrowser tablet;

    @BeforeAll
    void startTheTablet() {
        tablet = TabletBrowser.start(port);
    }

    @AfterAll
    void stopTheTablet() {
        tablet.close();
    }

    /** Альбомная: касание Темы в дереве — её карточка справа, дерево на месте, без перезагрузки. */
    @Test
    void tappingANodeOpensItsCardWithoutReload() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/taxonomy");
            page.waitForFunction("() => window.up !== undefined");
            assertThat(page.locator("#card .pane-empty").isVisible()).as("без узла карточка пуста").isTrue();
            page.evaluate(MARK);

            node(page, scene).tap();
            page.waitForURL(url -> url.contains("node=" + scene.topic().value()));
            Locator card = page.locator("#card");
            card.locator("h2").filter(new Locator.FilterOptions().setHasText(scene.topicName())).waitFor();
            card.locator(".problems a").first().waitFor();
            card.locator(".materials a").filter(new Locator.FilterOptions().setHasText(scene.materialName())).waitFor();
            assertThat(page.locator(".pane--list").isVisible()).as("дерево остаётся слева").isTrue();
            assertThat(node(page, scene).getAttribute("aria-current")).isEqualTo("page");
            assertThat(card.locator("details.more").count()).as("у Учителя нет форм правки").isZero();
            TabletBrowser.shot(page, "landscape-taxonomy-node");

            assertThat(page.evaluate(READ_MARK)).isEqualTo(UNCHANGED);
        }
    }

    /** Книжная: узел — одна карточка с «К списку», «К списку» возвращает дерево; всё без перезагрузки. */
    @Test
    void portraitShowsTheCardAloneWithBackToList() {
        Scene scene = scene();
        try (BrowserContext context = tablet.tablet(TabletBrowser.PORTRAIT)) {
            Page page = TabletBrowser.loggedIn(context, scene.teacher());
            page.navigate("/taxonomy");
            page.waitForFunction("() => window.up !== undefined");
            page.evaluate(MARK);

            node(page, scene).tap();
            Locator card = page.locator("#card");
            card.locator("h2").filter(new Locator.FilterOptions().setHasText(scene.topicName())).waitFor();
            assertThat(page.locator(".pane--list").isVisible()).as("в книжной видна одна карточка").isFalse();
            TabletBrowser.shot(page, "portrait-taxonomy-node");

            card.locator(".to-list a").tap();
            page.locator(".pane--list").waitFor();
            assertThat(node(page, scene).isVisible()).isTrue();

            assertThat(page.evaluate(READ_MARK)).isEqualTo(UNCHANGED);
        }
    }

    /** «Главная» с полосы — без перезагрузки; «Помощник» — полной загрузкой (Р5). */
    @Test
    void homeSwapsThePanelAndAssistantLoadsInFull() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                page.navigate("/taxonomy");
                page.waitForFunction("() => window.up !== undefined");
                page.evaluate(MARK);

                page.locator(".rail a.raillink[href='/']").tap();
                page.waitForURL(url -> url.endsWith("/"));
                page.locator(".rail a.raillink[href='/'][aria-current=page]").waitFor();
                assertThat(page.evaluate(READ_MARK)).as(orientation.name() + " главная").isEqualTo(UNCHANGED);

                page.locator(".rail a.raillink[href='/assistant']").tap();
                page.waitForURL(url -> url.endsWith("/assistant"));
                page.waitForLoadState();
                page.locator(".rail a.raillink[href='/assistant'][aria-current=page]").waitFor();
                assertThat(page.evaluate(READ_MARK)).as(orientation.name() + " Помощник").isNull();
            }
        }
    }

    /** Полоса, дерево и «К списку» — не меньше 44×44 px. */
    @Test
    void targetsAreLargeEnough() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                for (String address : scene.addresses().values()) {
                    page.navigate(address);
                    page.waitForLoadState();
                    assertThat(tooSmall(page, ".rail a, .rail button, .tree a, .to-list a"))
                            .as(orientation.name() + " " + address).isEmpty();
                }
            }
        }
    }

    /** Каждая страница — с полосой и без прокрутки вбок. */
    @Test
    void everyPageHasTheRailAndNoSidewaysScroll() {
        for (Orientation orientation : BOTH) {
            Scene scene = scene();
            try (BrowserContext context = tablet.tablet(orientation)) {
                Page page = TabletBrowser.loggedIn(context, scene.teacher());
                scene.addresses().forEach((name, address) -> {
                    page.navigate(address);
                    page.waitForLoadState();
                    TabletBrowser.shot(page, orientation.name() + "-" + name);

                    assertThat(page.locator("nav.rail").isVisible()).as(orientation.name() + " " + address).isTrue();
                    assertThat(page.locator("header.topbar").count()).as(orientation.name() + " " + address).isZero();
                    Object wider = page.evaluate(
                            "() => document.documentElement.scrollWidth > document.documentElement.clientWidth");
                    assertThat(wider).as(orientation.name() + " " + address).isEqualTo(false);
                });
            }
        }
    }

    private record Scene(TestAccounts.Account teacher, TaxonomyNodeId topic, String topicName,
                         ProblemId problem, TheoryMaterialId material, String materialName) {

        Map<String, String> addresses() {
            Map<String, String> addresses = new LinkedHashMap<>();
            addresses.put("home", "/");
            addresses.put("taxonomy", "/taxonomy");
            addresses.put("taxonomy-node", "/taxonomy?node=" + topic.value());
            addresses.put("problem", "/problems/" + problem.value());
            addresses.put("problem-viewer", "/problems/" + problem.value() + "/condition");
            addresses.put("theory", "/theory/" + material.value());
            addresses.put("theory-viewer", "/theory/" + material.value() + "/view");
            addresses.put("assistant", "/assistant");
            addresses.put("dictionaries", "/dictionaries");
            return addresses;
        }
    }

    private Scene scene() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        String topicName = TestLibrary.unique("Тема");
        TaxonomyNodeId topic = nodes.create(topicName, null);
        String materialName = TestLibrary.unique("Тождества");
        ProblemId problem = library.renderableProblem(topic);
        TheoryMaterialId material = library.material(topic, materialName, TestLibrary.renderablePdf(2));
        return new Scene(teacher, topic, topicName, problem, material, materialName);
    }

    /** Ссылка узла обстановки в дереве. */
    private static Locator node(Page page, Scene scene) {
        return page.locator(".tree a[href*='node=" + scene.topic().value() + "']");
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
