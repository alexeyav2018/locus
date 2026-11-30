package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import javax.imageio.ImageIO;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.user.Role;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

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

    @Autowired
    private JsonMapper jsonMapper;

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

    /**
     * Chrome на Android ставит приложение только с растровыми значками 192 и 512
     * (manifest-png-icons): каждый значок манифеста отдаётся без входа с объявленным
     * типом, PNG — объявленного размера и с записями «any» и «maskable».
     */
    @Test
    void everyManifestIconIsServedAndThePngOnesCoverInstallation() throws IOException {
        Browser visitor = new Browser(port);
        JsonNode icons = jsonMapper.readTree(visitor.get("/manifest.webmanifest").body()).get("icons");
        assertThat(icons.get(0).get("src").asString()).as("SVG первым — для настольного Chrome").isEqualTo("/icon.svg");

        Map<String, Set<String>> pngPurposes = new HashMap<>();
        for (JsonNode icon : icons) {
            String src = icon.get("src").asString();
            String type = icon.get("type").asString();
            Browser.Page served = visitor.get(src);
            assertThat(served.status()).as(src).isEqualTo(200);
            assertThat(served.contentType()).as(src).contains(type);
            if (type.equals("image/png")) {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(visitor.getBytes(src)));
                assertThat(image.getWidth() + "x" + image.getHeight()).as(src).isEqualTo(icon.get("sizes").asString());
                pngPurposes.computeIfAbsent(icon.get("sizes").asString(), size -> new HashSet<>())
                        .add(icon.get("purpose").asString());
            }
        }
        assertThat(pngPurposes)
                .containsEntry("192x192", Set.of("any", "maskable"))
                .containsEntry("512x512", Set.of("any", "maskable"));
    }
}
