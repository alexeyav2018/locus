package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.user.Role;

/**
 * Принадлежность экрана — классом области на {@code <main>}, которым
 * {@code locus.css} окрашивает заголовок (scope-color-heading, Р1–Р2).
 */
class ScreenAreaColorTest extends IntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Test
    void libraryIsSharedCabinetIsPersonalHomeIsNeither() {
        Browser browser = new Browser(port);
        TestAccounts.Account account = accounts.settled(Role.TEACHER, Role.ADMINISTRATOR);
        browser.logIn(account.login(), account.password());

        assertThat(browser.get("/problems").body()).contains("Поиск Задач")
                .containsPattern("<main id=\"main\" class=\"[^\"]*area--shared")
                .doesNotContain("Общая библиотека");
        assertThat(browser.get("/students").body())
                .containsPattern("<main id=\"main\" class=\"[^\"]*area--personal")
                .doesNotContain("Мой кабинет");
        assertThat(browser.get("/problems/intake").body())
                .containsPattern("<main id=\"main\" class=\"[^\"]*area--personal");
        assertThat(browser.get("/").body()).doesNotContain("area--");
    }
}
