package ru.locus.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.TestAccounts;
import ru.locus.user.DeviceLoginRepository;
import ru.locus.user.Role;

/**
 * Требование «Завершение всех входов» (ADR-0067, design.md изменения
 * {@code device-remember-login}, Р8): удаляются не только записи устройств,
 * но и живые сеансы — потерянное устройство, которым пользуются,
 * перестаёт работать сразу, а не после истечения сеанса.
 */
class DeviceLoginEndTest extends IntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private DeviceLoginRepository devices;

    /** Сценарий «Смена пароля на одном из двух устройств». */
    @Test
    void changingThePasswordEndsTheOtherDeviceButKeepsThisOne() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser tablet = new Browser(port);
        tablet.logIn(account.login(), account.password());
        Browser computer = new Browser(port);
        computer.logIn(account.login(), account.password());

        Browser.Page changed = tablet.postForm("/password", Map.of(
                "currentPassword", account.password(),
                "newPassword", "новый-пароль-устройств"));

        assertThat(changed.redirectsTo("/")).isTrue();
        assertThat(computer.get("/").redirectsTo("/login"))
                .as("живой сеанс другого устройства завершён")
                .isTrue();
        computer.loseSession();
        assertThat(computer.get("/").redirectsTo("/login"))
                .as("и его долгий вход забыт")
                .isTrue();
        assertThat(tablet.get("/").status())
                .as("сеанс устройства, где сменили пароль, жив")
                .isEqualTo(200);
        tablet.loseSession();
        assertThat(tablet.get("/").status())
                .as("и оно по-прежнему помнит вход")
                .isEqualTo(200);
        assertThat(devices.countOf(account.login())).isEqualTo(1);
    }

    /** Сценарий «Администратор завершает все входы». */
    @Test
    void endingAllLoginsLeadsEveryDeviceToTheLoginForm() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser tablet = new Browser(port);
        tablet.logIn(account.login(), account.password());
        Browser computer = new Browser(port);
        computer.logIn(account.login(), account.password());

        Browser.Page done = administrator().postForm("/users/" + account.id().value() + "/logins/end", Map.of());

        assertThat(done.redirectsTo("/users")).isTrue();
        assertEnded(tablet);
        assertEnded(computer);
        assertThat(devices.countOf(account.login())).isZero();
    }

    /** Сценарий «Сброс пароля завершает все входы». */
    @Test
    void resettingThePasswordEndsAllLogins() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser tablet = new Browser(port);
        tablet.logIn(account.login(), account.password());
        Browser computer = new Browser(port);
        computer.logIn(account.login(), account.password());

        administrator().postForm("/users/" + account.id().value() + "/password",
                Map.of("newPassword", "назначенный-пароль"));

        assertEnded(tablet);
        assertEnded(computer);
        assertThat(devices.countOf(account.login())).isZero();
    }

    /** Кнопка есть в строке каждой учётной записи на странице Администратора. */
    @Test
    void theUsersPageOffersTheAction() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);

        Browser.Page page = administrator().get("/users");

        assertThat(page.body())
                .contains("/users/" + account.id().value() + "/logins/end")
                .contains("Завершить все входы");
    }

    /** Учитель не завершает чужие входы — и свои этим действием тоже. */
    @Test
    void aTeacherIsNotAllowedToEndLogins() {
        TestAccounts.Account victim = accounts.settled(Role.TEACHER);
        Browser victimBrowser = new Browser(port);
        victimBrowser.logIn(victim.login(), victim.password());
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(teacher.login(), teacher.password());

        Browser.Page refused = browser.postForm("/users/" + victim.id().value() + "/logins/end", Map.of());

        assertThat(refused.status()).isEqualTo(403);
        assertThat(victimBrowser.get("/").status()).isEqualTo(200);
        assertThat(devices.countOf(victim.login())).isEqualTo(1);
    }

    private Browser administrator() {
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = new Browser(port);
        browser.logIn(administrator.login(), administrator.password());
        return browser;
    }

    private static void assertEnded(Browser device) {
        assertThat(device.get("/").redirectsTo("/login"))
                .as("живой сеанс завершён")
                .isTrue();
        device.loseSession();
        assertThat(device.get("/").redirectsTo("/login"))
                .as("долгий вход забыт")
                .isTrue();
    }
}
