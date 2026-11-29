package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.user.Role;

/**
 * Что каркас подключает (ADR-0066, tablet-shell, design.md Р1): Unpoly с постоянного
 * адреса {@link UnpolyResources#SCRIPT} перед {@code locus.js} и манифест приложения. Путь скрипта собран
 * каталог версии внутри WebJar; если WebJar поменял раскладку, страница
 * сослалась бы на пустоту — и молча работала бы без скрипта. Поэтому проверяется, что по пути со страницы отдаётся файл.
 */
class ShellScriptsTest extends IntegrationTest {

    private static final Pattern UNPOLY = Pattern.compile("<script src=\"(" + Pattern.quote(UnpolyResources.SCRIPT) + ")\" defer>");

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Test
    void aPageLoadsUnpolyBeforeItsOwnScript() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        String body = browser.get("/").body();

        Matcher unpoly = UNPOLY.matcher(body);
        assertThat(unpoly.find()).as("страница подключает Unpoly").isTrue();
        assertThat(body.indexOf(unpoly.group(1)))
                .as("Unpoly подключён раньше locus.js")
                .isLessThan(body.indexOf("/js/locus.js"));
        assertThat(body).contains("<link rel=\"manifest\" href=\"/manifest.webmanifest\">");
    }

    /** Форма входа и смена пароля — без входа: скрипт им нужен так же. */
    @Test
    void unpolyIsServedWithoutLogin() {
        Browser visitor = new Browser(port);
        Matcher unpoly = UNPOLY.matcher(visitor.get("/login").body());
        assertThat(unpoly.find()).as("форма входа подключает Unpoly").isTrue();

        Browser.Page script = visitor.get(unpoly.group(1));
        assertThat(script.status()).isEqualTo(200);
        assertThat(script.contentType()).contains("javascript");
        assertThat(script.body()).contains("up.");
    }

    /** Манифест и значок — без входа и с типом, по которому браузер их узнаёт (Р7). */
    @Test
    void theManifestAndItsIconAreServedWithoutLogin() {
        Browser visitor = new Browser(port);
        Browser.Page manifest = visitor.get("/manifest.webmanifest");
        assertThat(manifest.status()).isEqualTo(200);
        assertThat(manifest.contentType()).contains("application/manifest+json");
        assertThat(manifest.body()).contains("\"start_url\": \"/\"").contains("/icon.svg");

        Browser.Page icon = visitor.get("/icon.svg");
        assertThat(icon.status()).isEqualTo(200);
        assertThat(icon.contentType()).contains("image/svg+xml");
    }
}
