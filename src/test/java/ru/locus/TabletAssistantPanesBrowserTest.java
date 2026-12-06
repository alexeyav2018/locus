package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.BoundingBox;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.user.Role;

/**
 * Три панели страницы Помощника в настоящем браузере (спека
 * {@code assistant-chat}; design.md assistant-three-panes, Р1, Р8; tasks.md 4.2).
 *
 * <p>Сколько панелей рядом, решает контейнерный запрос по ширине
 * {@code .assistant} — HTTP-клиент этого не видит, поэтому Chromium.
 * Название Разговора даёт двойник команды по слову «название»: он
 * по-настоящему вызывает {@code name_conversation} на сервере MCP Локуса
 * с токеном Реплики.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletAssistantPanesBrowserTest extends IntegrationTest {

    /** Предел ожидания ответа: несколько циклов самообновления по 3 с. */
    private static final double PATIENCE_MS = 20_000;

    /** Название, которое двойник даёт Разговору по запросу из одного слова. */
    private static final String TITLE = "Лист по логарифмам";

    private static final String CONVERSATIONS = ".assistant-pane--conversations";
    private static final String DIALOG = ".assistant-pane--dialog";
    private static final String FILES = ".assistant-pane--files";

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    private TabletBrowser tablet;

    @BeforeAll
    void startTheTablet() {
        tablet = TabletBrowser.start(port);
    }

    @AfterAll
    void stopTheTablet() {
        tablet.close();
    }

    @Test
    void wideScreenShowsThreePanesSideBySideToTheAdministratorWithTheTitleFromTheAssistant() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, accounts.settled(Role.ADMINISTRATOR));
            askToName(page);

            assertThat(page.isVisible(CONVERSATIONS)).isTrue();
            assertThat(page.isVisible(DIALOG)).isTrue();
            assertThat(page.isVisible(FILES)).isTrue();
            BoundingBox conversations = page.locator(CONVERSATIONS).boundingBox();
            BoundingBox dialog = page.locator(DIALOG).boundingBox();
            BoundingBox files = page.locator(FILES).boundingBox();
            assertThat(conversations.x + conversations.width).as("Разговоры левее диалога").isLessThanOrEqualTo(dialog.x);
            assertThat(dialog.x + dialog.width).as("диалог левее файлов").isLessThanOrEqualTo(files.x);
            assertThat(page.isVisible("a:has-text('Разговоры')")).as("кнопок панелей рядом нет").isFalse();

            assertThat(page.locator(CONVERSATIONS + " [aria-current=page]").innerText())
                    .as("название от Помощника у показанного Разговора").contains(TITLE);
            assertNoProgress(page);
            TabletBrowser.shot(page, "assistant-panes-administrator-landscape");
        }
    }

    @Test
    void wideScreenShowsTwoPanesToTheTeacher() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, accounts.settled(Role.TEACHER));
            askToName(page);

            assertThat(page.isVisible(CONVERSATIONS)).isTrue();
            assertThat(page.isVisible(DIALOG)).isTrue();
            assertThat(page.locator(FILES).count()).as("файлов у Учителя нет").isZero();
            BoundingBox conversations = page.locator(CONVERSATIONS).boundingBox();
            BoundingBox dialog = page.locator(DIALOG).boundingBox();
            assertThat(conversations.x + conversations.width).isLessThanOrEqualTo(dialog.x);
            assertThat(page.locator(CONVERSATIONS).innerText()).contains(TITLE);
            assertNoProgress(page);
            TabletBrowser.shot(page, "assistant-panes-teacher-landscape");
        }
    }

    @Test
    void narrowScreenShowsTheDialogAndOpensPanesByButtons() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.PORTRAIT)) {
            Page page = TabletBrowser.loggedIn(context, accounts.settled(Role.ADMINISTRATOR));
            askToName(page);

            assertThat(page.isVisible(DIALOG)).as("без pane — диалог").isTrue();
            assertThat(page.isVisible(CONVERSATIONS)).isFalse();
            assertThat(page.isVisible(FILES)).isFalse();
            assertNoProgress(page);

            page.click(DIALOG + " a:has-text('Разговоры')");
            page.waitForURL(url -> url.contains("pane=conversations"));
            assertThat(page.isVisible(CONVERSATIONS)).isTrue();
            assertThat(page.isVisible(DIALOG)).isFalse();
            assertThat(page.locator(CONVERSATIONS).innerText()).contains(TITLE);
            TabletBrowser.shot(page, "assistant-panes-portrait-conversations");

            page.click(CONVERSATIONS + " a:has-text('К разговору')");
            page.waitForURL(url -> !url.contains("pane="));
            assertThat(page.isVisible(DIALOG)).isTrue();
            assertThat(page.isVisible(CONVERSATIONS)).isFalse();

            page.click(DIALOG + " a:has-text('Файлы (0)')");
            page.waitForURL(url -> url.contains("pane=files"));
            assertThat(page.isVisible(FILES)).isTrue();
            assertThat(page.isVisible(DIALOG)).isFalse();
            assertThat(page.locator(FILES).innerText()).contains("Файлов нет");

            page.click(FILES + " a:has-text('К разговору')");
            page.waitForURL(url -> !url.contains("pane="));
            assertThat(page.isVisible(DIALOG)).isTrue();
            TabletBrowser.shot(page, "assistant-panes-portrait-dialog");
        }
    }

    /** Первая Реплика «название»: двойник называет Разговор и отвечает. */
    private static void askToName(Page page) {
        page.navigate(Addresses.ASSISTANT);
        page.fill("textarea[name=prompt]", "название");
        page.click("form.turn-form button[type=submit]");
        page.waitForSelector("text=пользователь спайка agent-spike",
                new Page.WaitForSelectorOptions().setTimeout(PATIENCE_MS));
        page.waitForSelector("text=готово", new Page.WaitForSelectorOptions().setTimeout(PATIENCE_MS));
    }

    /** Хода Реплики на странице нет (Р2). */
    private static void assertNoProgress(Page page) {
        assertThat(page.locator(".turn-steps").count()).isZero();
        assertThat(page.content()).doesNotContain("Ход ·");
    }
}
