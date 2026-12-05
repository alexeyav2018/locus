package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.user.Role;

/**
 * Самообновление страницы Помощника в настоящем браузере (спека
 * {@code assistant-chat}, сценарий «Открыта по адресу Реплики»; design.md
 * assistant-refresh-anchor, Р3).
 *
 * <p>После отправки сервер ведёт на адрес Разговора с якорем Реплики, и
 * {@code meta refresh} без адреса браузер выполнял бы прокруткой к якорю,
 * не перечитывая страницу. HTTP-клиент этого не видит — поэтому Chromium.
 * Двойник команды по слову «медленно» отвечает через две секунды: ответ
 * может появиться на странице только перечитыванием.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TabletAssistantBrowserTest extends IntegrationTest {

    /** Предел ожидания ответа: несколько циклов самообновления по 3 с. */
    private static final double PATIENCE_MS = 20_000;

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
    void pageOpenedAtTheTurnAnchorRefreshesItselfUntilTheAnswer() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, accounts.settled(Role.TEACHER));
            page.navigate(Addresses.ASSISTANT);
            AtomicInteger loads = new AtomicInteger();
            page.onLoad(loaded -> loads.incrementAndGet());

            page.fill("textarea[name=prompt]", "медленно ответь");
            page.click("form.turn-form button[type=submit]");
            page.waitForURL(url -> url.contains("#turn-"));
            assertThat(page.content()).as("первый показ — Реплика ещё идёт").contains("работаю");

            page.waitForSelector("text=пользователь спайка agent-spike",
                    new Page.WaitForSelectorOptions().setTimeout(PATIENCE_MS));

            assertThat(page.content()).contains("готово").contains("Отправить");
            assertThat(loads.get()).as("страница перечитала себя сама").isGreaterThan(1);
            TabletBrowser.shot(page, "assistant-refreshed");
        }
    }
}
