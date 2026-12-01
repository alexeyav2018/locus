package ru.locus.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.HttpCookie;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.TestAccounts;
import ru.locus.TestClock;
import ru.locus.user.DeviceLoginRepository;
import ru.locus.user.Role;

/**
 * Требования «Устройство помнит вход неделю простоя», «Форма переживает
 * истечение сеанса» и «Завершение сеанса» (ADR-0067).
 *
 * Истечение сеанса и перезапуск системы с точки зрения браузера одинаковы:
 * кука сеанса есть, а сервер за ней ничего не знает — {@link Browser#loseSession()}.
 */
class DeviceLoginTest extends IntegrationTest {

    private static final String REMEMBER = DeviceRememberMeServices.COOKIE;

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private DeviceLoginRepository devices;

    @Autowired
    private TestClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    /** Сценарий «Вход формой запоминает устройство». */
    @Test
    void loginThroughTheFormSetsALongLivedCookie() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);

        Browser.Page login = browser.logIn(account.login(), account.password());

        assertThat(login.setCookies())
                .as("без галочки: каждый вход формой ставит долгую куку")
                .anySatisfy(header -> assertThat(header)
                        .startsWith(REMEMBER + "=")
                        .contains("Max-Age=604800")
                        .contains("Path=/")
                        .contains("Secure")
                        .contains("HttpOnly")
                        .contains("SameSite=Lax")
                        .doesNotContain("Domain="));
        assertThat(devices.countOf(account.login())).isEqualTo(1);
    }

    /** Сценарий «Сеанс истёк, устройство помнит вход»: и после перезапуска. */
    @Test
    void withoutALiveSessionTheDeviceLogsInByItself() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        String before = remembered(browser);

        browser.loseSession();
        Browser.Page home = browser.get("/");

        assertThat(home.status()).as("страница открылась без формы входа").isEqualTo(200);
        assertThat(remembered(browser)).as("токен устройства сменился").isNotEqualTo(before);
        browser.loseSession();
        assertThat(browser.get("/").status()).as("и новый токен снова впускает").isEqualTo(200);
    }

    /** Сценарий «Неделя простоя». */
    @Test
    void aWeekWithoutVisitsLeadsToTheLoginForm() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());

        clock.shift(Duration.ofDays(7).plusMinutes(1));
        browser.loseSession();

        assertThat(browser.get("/").redirectsTo("/login")).isTrue();
    }

    /** Скользящий срок: автовход на шестой день продлевает запись ещё на неделю. */
    @Test
    void everyAutomaticLoginExtendsTheTermByAWeek() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());

        clock.shift(Duration.ofDays(6));
        browser.loseSession();
        assertThat(browser.get("/").status()).isEqualTo(200);

        clock.shift(Duration.ofDays(12));
        browser.loseSession();
        assertThat(browser.get("/").status())
                .as("от последнего автовхода прошло 6 дней, а не 12")
                .isEqualTo(200);
    }

    /** Сценарий «Два обращения с прежней кукой». */
    @Test
    void twoSimultaneousRequestsWithTheSameCookieBothPass() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser first = new Browser(port);
        first.logIn(account.login(), account.password());
        String cookie = remembered(first);
        Browser second = new Browser(port);
        second.putCookie(REMEMBER, cookie);
        first.loseSession();
        second.loseSession();

        List<Browser.Page> pages = List.of(
                        CompletableFuture.supplyAsync(() -> first.get("/")),
                        CompletableFuture.supplyAsync(() -> second.get("/")))
                .stream().map(CompletableFuture::join).toList();

        assertThat(pages).allSatisfy(page -> assertThat(page.status()).isEqualTo(200));
        assertThat(devices.countOf(account.login()))
                .as("параллельный запрос не принят за кражу куки")
                .isEqualTo(1);
    }

    /** Прежний токен после окна в 30 секунд уже не впускает. */
    @Test
    void theReplacedTokenIsAcceptedOnlyBriefly() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser first = new Browser(port);
        first.logIn(account.login(), account.password());
        String cookie = remembered(first);
        first.loseSession();
        first.get("/");

        clock.shift(Duration.ofMinutes(1));
        Browser late = new Browser(port);
        late.putCookie(REMEMBER, cookie);

        assertThat(late.get("/").redirectsTo("/login")).isTrue();
    }

    /** Сценарий «Подделанная кука»: устаревший токен — признак кражи. */
    @Test
    void aStaleTokenEndsAllLoginsOfTheUser() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser owner = new Browser(port);
        owner.logIn(account.login(), account.password());
        Browser other = new Browser(port);
        other.logIn(account.login(), account.password());
        String stolen = remembered(owner);
        owner.loseSession();
        owner.get("/");
        owner.loseSession();
        owner.get("/");

        Browser thief = new Browser(port);
        thief.putCookie(REMEMBER, stolen);

        assertThat(thief.get("/").redirectsTo("/login")).isTrue();
        assertThat(devices.countOf(account.login()))
                .as("все записи устройств пользователя удалены")
                .isZero();
    }

    /** Сценарий «Выход на одном из двух устройств». */
    @Test
    void logOutOnOneDeviceKeepsTheOther() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser tablet = new Browser(port);
        tablet.logIn(account.login(), account.password());
        Browser computer = new Browser(port);
        computer.logIn(account.login(), account.password());

        tablet.logOut();

        tablet.loseSession();
        assertThat(tablet.get("/").redirectsTo("/login"))
                .as("вышедшее устройство вход забыло")
                .isTrue();
        computer.loseSession();
        assertThat(computer.get("/").status())
                .as("другое устройство по-прежнему помнит вход")
                .isEqualTo(200);
    }

    /** Сценарий «Отправка формы после истечения сеанса». */
    @Test
    void aFormOpenedBeforeTheSessionExpiredIsAccepted() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        String token = browser.csrfToken("/students");

        browser.loseSession();
        Browser.Page done = browser.postForm("/students", Map.of("name", "Сохранённый Ученик"), token);

        assertThat(done.status()).isIn(302, 303);
        assertThat(done.location()).as("Ученик заведён — переход на карточку").matches(".*/students/\\d+$");
    }

    /** Две вкладки с формами: автовход по первой не ломает вторую. */
    @Test
    void aSecondOpenFormSurvivesTheAutomaticLoginOfTheFirst() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        String first = browser.csrfToken("/students");
        String second = browser.csrfToken("/students");

        browser.loseSession();
        browser.postForm("/students", Map.of("name", "Первая вкладка"), first);
        Browser.Page done = browser.postForm("/students", Map.of("name", "Вторая вкладка"), second);

        assertThat(done.location()).matches(".*/students/\\d+$");
    }

    private static String remembered(Browser browser) {
        return browser.cookie(REMEMBER).map(HttpCookie::getValue)
                .orElseThrow(() -> new AssertionError("кука долгого входа не сохранена"));
    }
}
