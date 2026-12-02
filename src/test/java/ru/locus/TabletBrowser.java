package ru.locus;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;

/**
 * Планшет для тестов каркаса: настоящий Chromium в контейнере
 * {@code mcr.microsoft.com/playwright}, к которому клиент Playwright
 * подключается по сети (design.md tablet-shell, Р8).
 *
 * Контейнер — свой образ {@code locus-playwright:<версия>} поверх
 * официального, с установленным npm-пакетом {@code playwright}
 * ({@code src/test/resources/playwright/Dockerfile}): сервер браузера
 * стартует без {@code npx} и без сети. Образ собирается Testcontainers
 * и остаётся в Docker между запусками, повторная сборка берёт слои
 * из кеша; в сеть ходит только первая сборка на машине и подъём версии
 * (design.md playwright-image-offline).
 *
 * Браузер на машину не ставится: клиенту запрещено его скачивать
 * ({@code PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD} в surefire), он живёт
 * в контейнере, как база и хранилище, — Docker и так обязателен
 * (ADR-0023). Версии клиента и образа задаёт одно свойство
 * {@code playwright.version} в {@code pom.xml}; surefire передаёт его
 * системным свойством, и без него опора падает, а не берёт «какую-нибудь».
 *
 * Локус в контейнере виден как {@code host.testcontainers.internal}:
 * порт приложения открывается контейнеру до его запуска. Один контейнер
 * на тестовый класс — {@link #close()} в {@code @AfterAll}.
 *
 * Снимки экрана кладутся в {@code target/tablet/} — для глаза, а не для
 * сравнения пикселей: шрифты среды дали бы ложные падения.
 */
public final class TabletBrowser implements AutoCloseable {

    /** Альбомная ориентация планшета 10″. */
    public static final Orientation LANDSCAPE = new Orientation("landscape", 1280, 800);

    /** Книжная ориентация того же планшета. */
    public static final Orientation PORTRAIT = new Orientation("portrait", 800, 1280);

    private static final int SERVER_PORT = 3000;
    private static final Duration STARTUP = Duration.ofMinutes(1);
    private static final Path SHOTS = Paths.get("target", "tablet");

    public record Orientation(String name, int width, int height) {
    }

    private final GenericContainer<?> container;
    private final Playwright playwright;
    private final Browser browser;
    private final String baseUrl;

    private TabletBrowser(GenericContainer<?> container, Playwright playwright, Browser browser, String baseUrl) {
        this.container = container;
        this.playwright = playwright;
        this.browser = browser;
        this.baseUrl = baseUrl;
    }

    /** Поднимает браузер, которому виден Локус на порту {@code localPort} этой машины. */
    public static TabletBrowser start(int localPort) {
        String version = System.getProperty("playwright.version");
        if (version == null || version.isBlank()) {
            throw new IllegalStateException(
                    "Нет системного свойства playwright.version — тест запущен не через surefire из pom.xml");
        }
        Testcontainers.exposeHostPorts(localPort);
        ImageFromDockerfile image = new ImageFromDockerfile("locus-playwright:" + version, false)
                .withFileFromClasspath("Dockerfile", "playwright/Dockerfile")
                .withBuildArg("PLAYWRIGHT_VERSION", version);
        GenericContainer<?> container = new GenericContainer<>(image)
                .withAccessToHost(true)
                .withWorkingDirectory("/home/pwuser")
                .withCreateContainerCmdModifier(cmd -> cmd.withUser("pwuser"))
                .withCommand("/bin/sh", "-c",
                        "playwright run-server --port " + SERVER_PORT + " --host 0.0.0.0")
                .withExposedPorts(SERVER_PORT)
                .waitingFor(Wait.forLogMessage(".*Listening on.*", 1).withStartupTimeout(STARTUP));
        container.start();
        Playwright playwright = Playwright.create();
        Browser browser = playwright.chromium().connect(
                "ws://" + container.getHost() + ":" + container.getMappedPort(SERVER_PORT) + "/");
        return new TabletBrowser(container, playwright, browser, "http://host.testcontainers.internal:" + localPort);
    }

    /** Новый сеанс планшета: касание, мобильный режим, своя cookie. */
    public BrowserContext tablet(Orientation orientation) {
        return tablet(orientation, true);
    }

    /** Сеанс планшета с выключенным скриптом — проверка «без скрипта — полные страницы». */
    public BrowserContext tablet(Orientation orientation, boolean javaScript) {
        return browser.newContext(new Browser.NewContextOptions()
                .setBaseURL(baseUrl)
                .setViewportSize(orientation.width(), orientation.height())
                .setHasTouch(true)
                .setIsMobile(true)
                .setJavaScriptEnabled(javaScript)
                .setLocale("ru-RU"));
    }

    /** Вход формой — как человек: имя, пароль, «Войти». */
    public static Page loggedIn(BrowserContext context, TestAccounts.Account account) {
        Page page = context.newPage();
        page.navigate("/login");
        page.fill("#username", account.login());
        page.fill("#password", account.password());
        page.click("form button[type=submit]");
        page.waitForURL(url -> !url.contains("/login"));
        return page;
    }

    /** Снимок страницы целиком в {@code target/tablet/<имя>.png}. */
    public static void shot(Page page, String name) {
        Page.ScreenshotOptions options = new Page.ScreenshotOptions().setPath(SHOTS.resolve(name + ".png"));
        try {
            page.screenshot(options.setFullPage(true));
        } catch (com.microsoft.playwright.PlaywrightException tooTall) {
            // Chrome не снимает страницу выше предела своей текстуры; в полном
            // прогоне общая база делает Владение длинным. Снимок — для глаза,
            // проверка от него не зависит: хватит видимой области.
            page.screenshot(options.setFullPage(false));
        }
    }

    @Override
    public void close() {
        try {
            browser.close();
            playwright.close();
        } finally {
            container.stop();
        }
    }
}
