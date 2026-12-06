package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.FilePayload;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.user.Role;

/**
 * Набор вложений Реплики в настоящем браузере (спека {@code assistant-chat},
 * требование «Вложения копятся в наборе, вставка — в любом месте страницы»;
 * design.md conversation-files, Р4, Р5).
 *
 * <p>Набор держит скрипт страницы, поэтому HTTP-клиент его не видит —
 * нужен Chromium. Системный буфер обмена не нужен: событие {@code paste}
 * с {@code DataTransfer} собирается в странице скриптом.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AssistantAttachBrowserTest extends IntegrationTest {

    /** Предел ожидания ответа: несколько циклов самообновления по 3 с. */
    private static final double PATIENCE_MS = 20_000;

    private static final String LIST = "[data-attachments] li > span";

    /**
     * Вставка: аргумент — {@code [имя, вид, base64 содержимого, текст или null, селектор цели]}.
     * Текст кладётся в буфер рядом с файлом, как это делают Excel и Word.
     */
    private static final String PASTE = """
            ([name, type, content, text, target]) => {
                const bytes = Uint8Array.from(atob(content), c => c.charCodeAt(0));
                const data = new DataTransfer();
                if (text !== null) {
                    data.setData('text/plain', text);
                }
                data.items.add(new File([bytes], name, {type}));
                const event = new ClipboardEvent('paste', {clipboardData: data, bubbles: true, cancelable: true});
                document.querySelector(target).dispatchEvent(event);
            }""";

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

    /**
     * Сценарии «Снимок экрана», «Текст в буфере» и «Лишний файл убирается»:
     * два выбранных кнопкой файла и вставка вне поля — три в наборе;
     * вставка текста с картинкой в поле запроса набор не меняет; второй
     * убран крестиком — Помощник получает строки о первом и третьем.
     */
    @Test
    void pastedPictureJoinsTheSetAndRemovedFileIsNotSent() throws IOException {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
            Page page = TabletBrowser.loggedIn(context, administrator);
            page.navigate(Addresses.ASSISTANT);
            String png = Base64.getEncoder().encodeToString(png());

            page.setInputFiles("input[data-attach-files]", new FilePayload[] {
                    new FilePayload("один.png", "image/png", png()),
                    new FilePayload("два.png", "image/png", png())});
            page.evaluate(PASTE, Arrays.asList("image.png", "image/png", png, null, "h1"));

            assertThat(page.locator(LIST).allTextContents())
                    .containsExactly("один.png", "два.png", "Вставка 1.png");

            page.evaluate(PASTE, List.of("image.png", "image/png", png, "ячейка таблицы", "textarea[name=prompt]"));

            assertThat(page.locator(LIST).allTextContents()).as("текст в поле запроса набор не меняет")
                    .containsExactly("один.png", "два.png", "Вставка 1.png");

            page.click("[data-attachments] button[aria-label='Убрать «два.png»']");

            assertThat(page.locator(LIST).allTextContents()).containsExactly("один.png", "Вставка 1.png");
            assertThat(page.evaluate("document.querySelector('input[data-attach-files]').files.length"))
                    .isEqualTo(2);

            page.fill("textarea[name=prompt]", "ответ: что на листах?");
            page.click("form.turn-form button[type=submit]");
            page.waitForURL(url -> url.contains("#turn-"));
            page.waitForSelector("text=Отправить", new Page.WaitForSelectorOptions().setTimeout(PATIENCE_MS));

            String content = page.content();
            assertThat(content).as("в диалоге строк о файлах нет (assistant-layout-tidy, Р1)")
                    .doesNotContain("загружен черновик сборки");
            String received = AssistantDouble.record(administrator.id());
            int first = received.indexOf("Файл 1: загружен черновик сборки");
            int third = received.indexOf("Файл 2: загружен черновик сборки");
            assertThat(first).isPositive().isLessThan(third);
            assertThat(received.substring(first, received.indexOf('\n', first))).contains("«один.png»");
            assertThat(received.substring(third, received.indexOf('\n', third))).contains("«Вставка 1.png»");
            assertThat(content).doesNotContain("два.png");
            TabletBrowser.shot(page, "assistant-attached");
        }
    }

    /** Сценарий «Скопированный файл»: PDF из проводника ложится в набор своим именем. */
    @Test
    void copiedFileKeepsItsName() {
        try (BrowserContext context = tablet.tablet(TabletBrowser.LANDSCAPE)) {
            Page page = TabletBrowser.loggedIn(context, accounts.settled(Role.ADMINISTRATOR));
            page.navigate(Addresses.ASSISTANT);

            page.evaluate(PASTE, List.of("лист.pdf", "application/pdf",
                    Base64.getEncoder().encodeToString("%PDF-1.4".getBytes()), "/home/teacher/лист.pdf", "body"));

            assertThat(page.locator(LIST).allTextContents()).containsExactly("лист.pdf");
            assertThat(page.textContent("[data-paste-status]")).contains("лист.pdf");
        }
    }

    /**
     * Признак готовности assistant-layout-tidy в окне 1470×900: надпись
     * браузера у поля файлов прозрачна, имя — в наборе; после Реплики
     * с файлом диалог не уже 48rem, панели Разговоров и файлов — у краёв
     * рабочей области, в запросе на экране нет строки о файле, а Помощник
     * её получил (design.md Р1, Р5, Р6, Р7).
     */
    @Test
    void wideWindowGivesTheDialogTheWholeWorkspace() throws IOException {
        TabletBrowser.Orientation wide = new TabletBrowser.Orientation("wide", 1470, 900);
        try (BrowserContext context = tablet.tablet(wide)) {
            TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
            Page page = TabletBrowser.loggedIn(context, administrator);
            page.navigate(Addresses.ASSISTANT);

            page.setInputFiles("input[data-attach-files]",
                    new FilePayload("лист.png", "image/png", png()));

            assertThat(page.evaluate("getComputedStyle(document.querySelector('input[data-attach-files]')).color"))
                    .as("надпись браузера у поля прозрачна (Р6)").isEqualTo("rgba(0, 0, 0, 0)");
            assertThat(page.locator(LIST).allTextContents()).containsExactly("лист.png");

            page.fill("textarea[name=prompt]", "что на листе?");
            page.click("form.turn-form button[type=submit]");
            page.waitForURL(url -> url.contains("#turn-"));
            page.waitForSelector("text=Отправить", new Page.WaitForSelectorOptions().setTimeout(PATIENCE_MS));

            @SuppressWarnings("unchecked")
            Map<String, Number> box = (Map<String, Number>) page.evaluate("""
                    () => {
                        const rem = parseFloat(getComputedStyle(document.documentElement).fontSize);
                        const main = document.querySelector('.workspace-main');
                        const style = getComputedStyle(main);
                        const area = main.getBoundingClientRect();
                        const rect = selector => document.querySelector(selector).getBoundingClientRect();
                        return {
                            rem: rem,
                            dialog: rect('.assistant-pane--dialog').width,
                            areaLeft: area.left + parseFloat(style.paddingLeft),
                            areaRight: area.right - parseFloat(style.paddingRight),
                            conversationsLeft: rect('.assistant-pane--conversations').left,
                            filesRight: rect('.assistant-pane--files').right
                        };
                    }""");
            double rem = box.get("rem").doubleValue();
            assertThat(box.get("dialog").doubleValue()).as("ширина диалога (Р5)").isGreaterThanOrEqualTo(48 * rem);
            assertThat(box.get("conversationsLeft").doubleValue()).as("Разговоры у левого края")
                    .isCloseTo(box.get("areaLeft").doubleValue(), within(1.0));
            assertThat(box.get("filesRight").doubleValue()).as("файлы у правого края")
                    .isCloseTo(box.get("areaRight").doubleValue(), within(1.0));

            assertThat(page.locator(".turn-request").allTextContents()).containsExactly("что на листе?");
            assertThat(page.content()).doesNotContain("загружен черновик сборки");
            assertThat(AssistantDouble.record(administrator.id()))
                    .contains("что на листе?").contains("Файл 1: загружен черновик сборки");
            TabletBrowser.shot(page, "assistant-wide");
        }
    }

    private static byte[] png() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
