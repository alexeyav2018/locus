package ru.locus.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;
import ru.locus.Addresses;
import ru.locus.Browser;
import ru.locus.AssistantDouble;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.problem.AssemblyDraft;
import ru.locus.problem.AssemblyDraftService;
import ru.locus.user.Role;

/**
 * Страница разговора с Помощником (спека {@code assistant-chat}; design.md
 * assistant-chat, Р1–Р11) — настоящим HTTP, с тест-двойником команды,
 * отвечающим по первому слову запроса. Реплика идёт параллельно тесту,
 * поэтому конец её тест ждёт, перечитывая страницу, как это делает
 * {@code meta refresh}.
 *
 * <p>С командой по несуществующему пути — свой контекст Spring, в котором
 * Локус всё равно поднимается, а страница называет причину.
 */
class AssistantPageTest extends IntegrationTest {

    /** Сколько ждать конца Реплики: предел времени, запас на SIGTERM и на медленную машину. */
    private static final Duration PATIENCE = Duration.ofSeconds(30);

    private static final String REFRESH = "http-equiv=\"refresh\"";
    private static final String FORM = "name=\"prompt\"";
    private static final String TURNS = Addresses.ASSISTANT + "/turns";
    private static final Pattern TURN_ADDRESS = Pattern.compile("(/assistant\\?conversation=(\\d+))#turn-(\\d+)$");

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;
    @Autowired
    private AssemblyDraftService drafts;

    @Value("${locus.agent.version}")
    private String pinned;

    @AfterEach
    void logout() {
        LoggedIn.nobody();
    }

    /** Сценарий «Всё на месте» и «Пустое состояние». */
    @Test
    void teacherSeesThatTheAssistantIsAvailableAndWhatToWrite() {
        Browser.Page page = loggedIn(port, accounts.settled(Role.TEACHER)).get(Addresses.ASSISTANT);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body()).contains("Помощник доступен: Claude Code " + pinned)
                .doesNotContain("Помощник недоступен")
                .contains("Напишите, что сделать")
                .contains(FORM)
                .doesNotContain(REFRESH);
    }

    @Test
    void visitorWithoutLoginIsSentToTheLoginForm() {
        Browser.Page page = new Browser(port).get(Addresses.ASSISTANT);

        assertThat(page.redirectsTo(Addresses.LOGIN)).isTrue();
    }

    /** Сценарий «Пункт шапки»: «Кабинет» с «Помощником» видят обе роли (Р9). */
    @Test
    void headerHasTheAssistantItemForTeacherAndAdministrator() {
        for (Role role : List.of(Role.TEACHER, Role.ADMINISTRATOR)) {
            String home = loggedIn(port, accounts.settled(role)).get(Addresses.HOME).body();

            assertThat(home).as(role.name()).contains("href=\"" + Addresses.ASSISTANT + "\"");
        }
    }

    /** Сценарии «Первая реплика», «Завершилась» и «Тот же день». */
    @Test
    void sentPromptLeadsToItsConversationAndEndsWithAnswerAndCost() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));

        Turn turn = send(browser, "ответ на вопрос");
        String done = finished(browser, turn);

        assertThat(done).contains("ответ на вопрос")
                .contains("готово")
                .contains("пользователь спайка agent-spike")
                .contains("токенов входа")
                .contains("$0.0014")
                .contains(FORM)
                .contains("action=\"" + TURNS + "?conversation=" + turn.conversation() + "\"");
        assertThat(browser.get(Addresses.ASSISTANT).body()).contains("id=\"turn-" + turn.id() + "\"");
    }

    /** Сценарий «Реплика в том же Разговоре». */
    @Test
    void secondPromptStaysInTheShownConversation() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));
        Turn first = send(browser, "ответ первый");
        finished(browser, first);

        Turn second = send(browser, "ответ второй", first.conversation());
        String page = finished(browser, second);

        assertThat(second.conversation()).isEqualTo(first.conversation());
        assertThat(page.indexOf("id=\"turn-" + first.id() + "\""))
                .isLessThan(page.indexOf("id=\"turn-" + second.id() + "\""));
    }

    /**
     * Сценарий «Готовая Реплика» (assistant-three-panes, Р2): ход не показан
     * ни Учителю, ни Администратору, итог показан обоим. Что строки хода
     * хранятся, проверяет {@code TurnRunnerTest}.
     */
    @Test
    void callsAreNotShownButTheTotalIs() {
        for (Role role : List.of(Role.TEACHER, Role.ADMINISTRATOR)) {
            Browser browser = loggedIn(port, accounts.settled(role));

            String page = finished(browser, send(browser, "вызовы"));

            assertThat(page).as(role.name()).contains("готово").contains("токенов входа")
                    .doesNotContain("Ход ·").doesNotContain("turn-steps")
                    .doesNotContain("list_topics").doesNotContain("list_methods").doesNotContain("mcp__locus__");
        }
    }

    /** Сценарий «Прервано по шагам». */
    @Test
    void stepLimitSuggestsToContinue() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));

        String page = finished(browser, send(browser, "шаги"));

        assertThat(page).contains("прервано по шагам").contains("Напишите «продолжай»");
    }

    /** Сценарий «Неудача». */
    @Test
    void failureNamesTheCause() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));

        String page = finished(browser, send(browser, "падение"));

        assertThat(page).contains("не удалось").contains("процесс Помощника вышел с кодом 3");
    }

    /**
     * Сценарии «Пока идёт», «Реплика в другом Разговоре» и «Остановка
     * со страницы».
     */
    @Test
    void runningTurnRefreshesItselfAndIsStoppedFromThePage() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));
        Turn earlier = send(browser, "ответ в прежнем разговоре");
        finished(browser, earlier);

        assertThat(browser.get(Addresses.ASSISTANT + "?new=true").body())
                .contains(FORM).contains("action=\"" + TURNS + "\"");
        Turn running = send(browser, "зависание");
        assertThat(running.conversation()).isNotEqualTo(earlier.conversation());

        String page = browser.get(running.page()).body();
        assertThat(page).contains(REFRESH).contains("работаю").contains("Остановить").doesNotContain(FORM);
        assertThat(page).as("самообновление идёт на Разговор без якоря Реплики (assistant-refresh-anchor, Р1)")
                .contains("content=\"3; url=" + running.page() + "\"");
        assertThat(browser.get(running.page() + "&pane=conversations").body())
                .as("открытая панель переживает самообновление (assistant-three-panes, Р1)")
                .contains("content=\"3; url=" + running.page() + "&amp;pane=conversations\"")
                .contains("data-pane=\"conversations\"");
        assertThat(page).as("при самообновлении пункты полосы — обычные ссылки (tablet-rest, Р5)")
                .contains("class=\"rail\"").doesNotContain("up-follow");

        String other = browser.get(earlier.page()).body();
        assertThat(other).doesNotContain(REFRESH).doesNotContain(FORM)
                .contains("up-follow=\"true\"")
                .doesNotContainPattern("href=\"" + Addresses.ASSISTANT + "\"[^>]*up-follow")
                .contains("Помощник отвечает в")
                .contains("href=\"" + running.page() + "#turn-" + running.id() + "\"");

        Browser.Page stopped = browser.postForm(TURNS + "/" + running.id() + "/stop", Map.of());
        assertThat(stopped.location()).endsWith(running.page() + "#turn-" + running.id());
        assertThat(finished(browser, running)).contains("остановлено").contains(FORM);
    }

    /** Сценарии «Внутренняя ссылка», «Внешняя ссылка». */
    @Test
    void answerLinksLeadOnlyInsideWithReturnToTheConversation() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));
        Turn turn = send(browser, "ссылки");

        String page = finished(browser, turn);

        assertThat(page).contains("<a href=\"/problems?from=%2Fassistant%3Fconversation%3D"
                        + turn.conversation() + "\">Задачи</a>")
                .contains("сайт (https://example.com)")
                .doesNotContain("href=\"https://example.com");
    }

    /** Сценарии «Чужой Разговор по адресу» и «Список прежних». */
    @Test
    void anotherTeachersConversationIsNotFound() {
        Browser alice = loggedIn(port, accounts.settled(Role.TEACHER));
        Turn alices = send(alice, "ответ Алисе");
        finished(alice, alices);
        Browser bob = loggedIn(port, accounts.settled(Role.TEACHER));

        assertThat(bob.get(alices.page()).status()).isEqualTo(404);
        assertThat(bob.postForm(TURNS + "/" + alices.id() + "/stop", Map.of()).status()).isEqualTo(404);
        assertThat(bob.get(Addresses.ASSISTANT).body()).doesNotContain("ответ Алисе")
                .doesNotContain("href=\"" + alices.page() + "\"")
                .contains("Разговоров ещё нет");
    }

    /** Сценарии «Прежний Разговор» и «Новый разговор». */
    @Test
    void earlierConversationsAreLinks() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));
        Turn first = send(browser, "ответ о дробях");
        finished(browser, first);

        Browser.Page fresh = browser.get(Addresses.ASSISTANT + "?new=true");
        assertThat(fresh.body()).doesNotContain("id=\"turn-" + first.id() + "\"").contains(FORM)
                .contains("assistant-pane--conversations")
                .contains("href=\"" + first.page() + "\"")
                .contains("ответ о дробях")
                .as("на пустой странице ни один Разговор не отмечен показанным")
                .doesNotContainPattern("href=\"" + Pattern.quote(first.page()) + "\"[^>]*aria-current");

        assertThat(browser.get(first.page()).body()).as("показанный Разговор отмечен в панели")
                .containsPattern("href=\"" + Pattern.quote(first.page()) + "\"[^>]*aria-current=\"page\"");

        assertThat(browser.get(first.page()).body()).contains("id=\"turn-" + first.id() + "\"");
    }

    /**
     * Сценарий «Подтверждение называет несохранённое» и удаление со страницы
     * (conversation-owns-drafts, Р8): после удаления — страница без названного
     * Разговора, то есть последний из оставшихся.
     */
    @Test
    void deletionConfirmsWhatIsLostAndLeadsToTheLastRemaining() throws IOException {
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = loggedIn(port, administrator);
        Turn kept = send(browser, "ответ оставшийся");
        finished(browser, kept);
        browser.get(Addresses.ASSISTANT + "?new=true");
        Turn other = send(browser, "ответ удаляемый");
        finished(browser, other);
        LoggedIn.as(administrator);
        drafts.attach(new AssistantConversationId(other.conversation()),
                List.of(new AssemblyDraftService.Source("лист.jpg", new ByteArrayInputStream(jpeg()))));

        String page = browser.get(other.page()).body();
        assertThat(page).contains("Удалить разговор")
                .contains("data-locus-confirm=\"Удалить разговор? Пропадут несохранённые 1 файл. "
                        + "Это действие необратимо.\"")
                .contains("action=\"/assistant/conversations/" + other.conversation() + "/delete\"");

        Browser.Page deleted = browser.postForm(Addresses.ASSISTANT + "/conversations/" + other.conversation()
                + "/delete", Map.of());
        assertThat(deleted.status()).isEqualTo(302);
        assertThat(deleted.location()).endsWith(Addresses.ASSISTANT);
        assertThat(browser.get(other.page()).status()).isEqualTo(404);
        assertThat(drafts.own()).isEmpty();
        assertThat(browser.get(Addresses.ASSISTANT).body())
                .contains("id=\"turn-" + kept.id() + "\"")
                .doesNotContain("ответ удаляемый");
    }

    /** Сценарии «Идёт Реплика» и «Чужой Разговор» удаления. */
    @Test
    void conversationWithARunningTurnIsNotDeletedAndAForeignOneIsNotFound() {
        Browser alice = loggedIn(port, accounts.settled(Role.TEACHER));
        Turn running = send(alice, "зависание");
        String delete = Addresses.ASSISTANT + "/conversations/" + running.conversation() + "/delete";

        assertThat(alice.get(running.page()).body()).as("при идущей Реплике кнопки нет")
                .doesNotContain("Удалить разговор");
        Browser bob = loggedIn(port, accounts.settled(Role.TEACHER));
        assertThat(bob.postForm(delete, Map.of()).status()).isEqualTo(404);

        Browser.Page refused = alice.postForm(delete, Map.of());
        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body()).contains("дождитесь ответа или остановите её")
                .contains("id=\"turn-" + running.id() + "\"");

        alice.postForm(TURNS + "/" + running.id() + "/stop", Map.of());
        assertThat(finished(alice, running)).contains("Удалить разговор");
    }

    /** Текст подтверждения — числа словами в нужной форме, без несохранённого — только «необратимо». */
    @Test
    void confirmationNamesDraftsAndFilesInWords() {
        assertThat(AssistantController.confirmation(ConversationContent.Held.NONE))
                .isEqualTo("Удалить разговор? Это действие необратимо.");
        assertThat(AssistantController.confirmation(new ConversationContent.Held(2, 1)))
                .isEqualTo("Удалить разговор? Пропадут несохранённые 2 черновика Задачи и 1 файл. "
                        + "Это действие необратимо.");
        assertThat(AssistantController.confirmation(new ConversationContent.Held(5, 0)))
                .contains("5 черновиков Задачи.");
        assertThat(AssistantController.confirmation(new ConversationContent.Held(0, 3)))
                .contains("несохранённые 3 файла.");
    }

    /** Сценарий «Учитель без роли Администратора»: поле файлов и набор — только у Администратора. */
    @Test
    void onlyAdministratorHasTheFileField() {
        String teachers = loggedIn(port, accounts.settled(Role.TEACHER)).get(Addresses.ASSISTANT).body();
        String administrators = loggedIn(port, accounts.settled(Role.ADMINISTRATOR)).get(Addresses.ASSISTANT).body();

        assertThat(teachers).doesNotContain("type=\"file\"").doesNotContain("data-attach-files");
        assertThat(administrators).containsOnlyOnce("type=\"file\"")
                .contains("name=\"files\" multiple")
                .contains("data-attach-files").contains("data-attachments").contains("data-paste-status")
                .contains("сколько угодно")
                .doesNotContain("name=\"file1\"");
    }

    /**
     * Набор вложений и вставка (Р4, Р5) — раздел 9 {@code locus.js}: набор —
     * {@code DataTransfer}, присваиваемый полю; вставка в редактируемое поле
     * при тексте в буфере не трогается; картинка — «Вставка N». Поведение
     * в браузере проверяет {@link AssistantAttachBrowserTest}.
     */
    @Test
    void attachSectionKeepsTheSetInTheField() throws IOException {
        String script = Files.readString(Path.of("src/main/resources/static/js/locus.js"), StandardCharsets.UTF_8);
        String attach = script.substring(script.indexOf("// 9. Набор вложений Реплики"),
                script.indexOf("// 10. Счётчик отмеченного"));
        String styles = Files.readString(Path.of("src/main/resources/static/css/locus.css"), StandardCharsets.UTF_8);

        assertThat(attach).contains("new DataTransfer()", "field.files = state.set.files",
                "addEventListener('paste'", "'text/plain'", "'Вставка ' + state.pasted", "'jpeg' ? 'jpg'",
                "[data-attachments]", "[data-paste-status]");
        assertThat(script).doesNotContain("data-paste-file");
        assertThat(styles).contains(".attachments {", ".attachments button");
    }

    /** Сценарий «Снимок листа». */
    @Test
    void administratorsPhotoBecomesTheirAssemblyDraft() throws IOException {
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = loggedIn(port, administrator);

        Browser.Page sent = browser.postMultipart(TURNS, Map.of("prompt", "ответ: что на листе?"),
                List.of(new Browser.FilePart("files", "лист.jpg", "image/jpeg", jpeg())));
        String page = finished(browser, turn(sent));

        LoggedIn.as(administrator);
        AssemblyDraft draft = drafts.own().getFirst();
        assertThat(draft.originalName()).isEqualTo("лист.jpg");
        assertThat(AssistantDouble.record(administrator.id()))
                .contains("Файл 1: загружен черновик сборки " + draft.id().value() + " «лист.jpg»");
        assertThat(page).as("в диалоге — только слова учителя (assistant-layout-tidy, Р1)")
                .contains("ответ: что на листе?").doesNotContain("загружен черновик сборки");
    }

    /** Три файла одним полем: три черновика, строки в порядке, в каком их прислала страница. */
    @Test
    void threeFilesInOneFieldBecomeThreeDraftsInOrder() throws IOException {
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = loggedIn(port, administrator);

        Browser.Page sent = browser.postMultipart(TURNS, Map.of("prompt", "ответ: что на листе?"),
                List.of(new Browser.FilePart("files", "кадр один.jpg", "image/jpeg", jpeg()),
                        new Browser.FilePart("files", "кадр два.jpg", "image/jpeg", jpeg()),
                        new Browser.FilePart("files", "кадр три.jpg", "image/jpeg", jpeg())));
        String page = finished(browser, turn(sent));

        LoggedIn.as(administrator);
        assertThat(drafts.own()).hasSize(3);
        String received = AssistantDouble.record(administrator.id());
        int one = received.indexOf("Файл 1: загружен черновик сборки " + draftNamed("кадр один.jpg") + " «кадр один.jpg»");
        int two = received.indexOf("Файл 2: загружен черновик сборки " + draftNamed("кадр два.jpg") + " «кадр два.jpg»");
        int three = received.indexOf("Файл 3: загружен черновик сборки " + draftNamed("кадр три.jpg") + " «кадр три.jpg»");
        assertThat(one).isPositive().isLessThan(two);
        assertThat(two).isLessThan(three);
    }

    /**
     * Сценарии «Лист на 29 страниц» и «Возврат к диалогу» (design.md
     * conversation-file-viewer, Р1, Р3, Р6): все страницы картинками
     * с отложенной загрузкой, каждая — своим адресом; строка панели файлов —
     * ссылка на просмотр, открытый файл отмечен.
     */
    @Test
    void conversationFileIsViewedWithAllItsPagesLoadedLazily() throws IOException {
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = loggedIn(port, administrator);
        Turn turn = turn(browser.postMultipart(TURNS, Map.of("prompt", "ответ: что на листе?"),
                List.of(new Browser.FilePart("files", "лист.pdf", "application/pdf", pdf(29)),
                        new Browser.FilePart("files", "снимок.jpg", "image/jpeg", jpeg()))));
        String dialog = finished(browser, turn);
        LoggedIn.as(administrator);
        long sheet = draftNamed("лист.pdf");
        String viewer = turn.page() + "&file=1";

        assertThat(dialog).as("строка панели файлов — ссылка на просмотр без pane (Р7)")
                .contains("href=\"" + turn.page().replace("&", "&amp;") + "&amp;file=1\"")
                .contains("href=\"" + turn.page() + "&amp;file=2\"")
                .doesNotContain("file-viewer-pages");

        String page = browser.get(viewer).body();
        assertThat(page).contains("file-viewer-pages").contains("страниц: 29")
                .contains("<h1 id=\"viewer-title\">лист.pdf</h1>")
                .contains("class=\"file-viewer-back\"><a href=\"" + turn.page() + "\">← К разговору</a>")
                .as("диалог заменён просмотром").doesNotContain(FORM).doesNotContain("class=\"turns\"");
        Matcher pages = Pattern.compile("<img src=\"(/problems/drafts/" + sheet + "/pages/(\\d+))\" loading=\"lazy\"")
                .matcher(page.substring(page.indexOf("file-viewer-pages"), page.indexOf("</ol>", page.indexOf("file-viewer-pages"))));
        List<Integer> numbers = pages.results().map(found -> Integer.parseInt(found.group(2))).toList();
        assertThat(numbers).hasSize(29).isEqualTo(IntStream.rangeClosed(1, 29).boxed().toList());
        assertThat(page).as("открытый файл отмечен в панели файлов (Р6)")
                .containsPattern("file=1\"\\s+aria-current=\"page\"")
                .doesNotContainPattern("file=2\"\\s+aria-current");

        Browser.Page last = browser.get("/problems/drafts/" + sheet + "/pages/29");
        assertThat(last.status()).as("страница отдаётся по одной").isEqualTo(200);
        assertThat(browser.get(turn.page() + "&file=2").body()).contains("страниц: 1")
                .contains("/problems/drafts/" + draftNamed("снимок.jpg") + "/pages/1\" loading=\"lazy\"");
    }

    /** Сценарии «Чужой файл» и «Номера нет в Разговоре» (design.md conversation-file-viewer, Р2). */
    @Test
    void foreignOrAbsentFileIsNotFound() throws IOException {
        Browser owner = loggedIn(port, accounts.settled(Role.ADMINISTRATOR));
        Turn turn = turn(owner.postMultipart(TURNS, Map.of("prompt", "ответ: лист"),
                List.of(new Browser.FilePart("files", "лист.jpg", "image/jpeg", jpeg()))));
        finished(owner, turn);
        Browser other = loggedIn(port, accounts.settled(Role.ADMINISTRATOR));
        Browser teacher = loggedIn(port, accounts.settled(Role.TEACHER));
        Turn teachers = send(teacher, "ответ учителю");
        finished(teacher, teachers);

        assertThat(owner.get(turn.page() + "&file=1").status()).isEqualTo(200);
        assertThat(other.get(turn.page() + "&file=1").status()).as("чужой Разговор").isEqualTo(404);
        assertThat(owner.get(turn.page() + "&file=2").status()).as("номера нет в Разговоре").isEqualTo(404);
        assertThat(owner.get(turn.page() + "&file=0").status()).as("не положительный номер").isEqualTo(404);
        assertThat(owner.get(Addresses.ASSISTANT + "?file=1").status()).as("без Разговора").isEqualTo(404);
        assertThat(teacher.get(teachers.page() + "&file=1").status()).as("у Учителя файлов нет").isEqualTo(404);
    }

    /** Пока идёт Реплика, просмотр не перечитывает себя (design.md conversation-file-viewer, Р5). */
    @Test
    void viewerDoesNotRefreshItselfWhileTheTurnRuns() throws IOException {
        Browser browser = loggedIn(port, accounts.settled(Role.ADMINISTRATOR));
        Turn running = turn(browser.postMultipart(TURNS, Map.of("prompt", "зависание"),
                List.of(new Browser.FilePart("files", "лист.jpg", "image/jpeg", jpeg()))));

        assertThat(browser.get(running.page()).body()).contains(REFRESH);
        assertThat(browser.get(running.page() + "&file=1").body()).contains("file-viewer-pages")
                .doesNotContain(REFRESH);

        browser.postForm(TURNS + "/" + running.id() + "/stop", Map.of());
        finished(browser, running);
    }

    /** Сценарий «Неподходящий файл»: отказ называет файл, черновиков нет, текст на месте. */
    @Test
    void unsuitableFileRefusesTheWholeRequest() throws IOException {
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = loggedIn(port, administrator);

        Browser.Page refused = browser.postMultipart(TURNS, Map.of("prompt", "разбери лист двумя кадрами"),
                List.of(new Browser.FilePart("files", "лист.jpg", "image/jpeg", jpeg()),
                        new Browser.FilePart("files", "заметки.txt", "text/plain",
                                "не картинка".getBytes(java.nio.charset.StandardCharsets.UTF_8))));

        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body()).contains("Файл «заметки.txt» не подходит")
                .contains("разбери лист двумя кадрами")
                .doesNotContain("id=\"turn-");
        LoggedIn.as(administrator);
        assertThat(drafts.own()).isEmpty();
    }

    /** Сценарий «Пустой запрос». */
    @Test
    void emptyPromptIsRefusedOnTheSamePage() {
        Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));

        Browser.Page refused = browser.postForm(TURNS, Map.of("prompt", "  "));

        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body()).contains("Запрос Помощнику пуст").contains(FORM).doesNotContain(REFRESH);
        assertThat(browser.get(Addresses.ASSISTANT).body()).doesNotContain("id=\"turn-");
    }

    /** Сценарий «Без команды». */
    @Nested
    @TestPropertySource(properties = "locus.agent.command=target/no-such-claude")
    class WithoutTheCommand {

        @LocalServerPort
        private int port;

        @Autowired
        private TestAccounts accounts;

        @Test
        void pageNamesTheCauseHasNoFormAndOtherPagesWork() {
            Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));

            Browser.Page page = browser.get(Addresses.ASSISTANT);
            assertThat(page.status()).isEqualTo(200);
            assertThat(page.body()).contains("Помощник недоступен: команда Claude Code не найдена")
                    .contains("target/no-such-claude")
                    .doesNotContain(FORM)
                    .doesNotContain("Новый разговор");

            assertThat(browser.get(Addresses.HOME).status()).isEqualTo(200);
            assertThat(browser.get(Addresses.PROBLEMS).status()).isEqualTo(200);
            assertThat(browser.get(Addresses.SCHEDULE).status()).isEqualTo(200);
        }
    }

    /** Сценарий «Страница возвращает Помощника»: путь пуст при старте контекста, команда появляется в тесте. */
    @Nested
    @TestPropertySource(properties = "locus.agent.command=target/claude-repaired-by-page")
    class RepairedBeforeThePageIsOpened {

        @LocalServerPort
        private int port;

        @Autowired
        private TestAccounts accounts;

        @Test
        void pageBringsTheAssistantBackWithoutRestart() throws IOException {
            Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));
            assertThat(browser.get(Addresses.ASSISTANT).body())
                    .contains("Помощник недоступен: команда Claude Code не найдена");

            Path command = repair("target/claude-repaired-by-page");
            try {
                assertThat(browser.get(Addresses.ASSISTANT).body())
                        .contains("Помощник доступен: Claude Code")
                        .doesNotContain("Помощник недоступен")
                        .contains(FORM);
            } finally {
                Files.delete(command);
            }
        }
    }

    /** Сценарии «Запрос возвращает Помощника» и «Сбой продолжается». */
    @Nested
    @TestPropertySource(properties = "locus.agent.command=target/claude-repaired-by-request")
    class RepairedBeforeTheRequest {

        @LocalServerPort
        private int port;

        @Autowired
        private TestAccounts accounts;

        @Test
        void requestBringsTheAssistantBackWithoutRestart() throws IOException {
            Browser browser = loggedIn(port, accounts.settled(Role.TEACHER));

            Browser.Page refused = browser.postForm(TURNS, Map.of("prompt", "ответ: что на листе?"));
            assertThat(refused.status()).isEqualTo(200);
            assertThat(refused.body()).contains("команда Claude Code не найдена").doesNotContain("id=\"turn-");

            Path command = repair("target/claude-repaired-by-request");
            try {
                Turn turn = send(browser, "ответ: что на листе?");
                assertThat(finished(browser, turn)).contains("Помощник доступен: Claude Code");
            } finally {
                Files.delete(command);
            }
        }
    }

    /**
     * Сценарий «Сверх предела загрузки» — на пределе контейнера в килобайты,
     * чтобы не гонять по сети сотню мегабайт. Запрос отклоняет контейнер,
     * а страница ошибки переадресует в Разговор из адреса действия; отказ
     * показывается один раз.
     */
    @Nested
    @TestPropertySource(properties = {
            "spring.servlet.multipart.max-file-size=2KB",
            "spring.servlet.multipart.max-request-size=4KB"})
    class OverTheUploadLimit {

        @LocalServerPort
        private int port;

        @Autowired
        private TestAccounts accounts;

        @Test
        void refusalStaysInTheSameConversationAndSaysTheTextIsLost() {
            Browser browser = loggedIn(port, accounts.settled(Role.ADMINISTRATOR));
            Turn earlier = send(browser, "ответ до предела");
            finished(browser, earlier);

            Browser.Page refused = browser.postMultipart(TURNS + "?conversation=" + earlier.conversation(),
                    Map.of("prompt", "разбери тяжёлый лист"),
                    List.of(new Browser.FilePart("files", "тяжёлый.pdf", "application/pdf", new byte[8 * 1024])));

            assertThat(refused.location()).endsWith(earlier.page());
            String page = browser.get(earlier.page()).body();
            assertThat(page).contains("Файлы слишком велики: до 2 КБ на файл и до 4 КБ за один запрос")
                    .contains("Набранный текст не сохранился")
                    .contains("id=\"turn-" + earlier.id() + "\"")
                    .contains("action=\"" + TURNS + "?conversation=" + earlier.conversation() + "\"")
                    .doesNotContain("разбери тяжёлый лист");
            assertThat(browser.get(earlier.page()).body()).doesNotContain("Файлы слишком велики");
        }
    }

    /**
     * Начатая со страницы Реплика.
     *
     * @param page адрес её Разговора, без якоря
     */
    /** Кладёт по пути рабочую команду — обёртку двойника: свои заготовки он ищет рядом с настоящим путём. */
    private static Path repair(String path) throws IOException {
        Path command = Path.of(path).toAbsolutePath();
        Path repaired = Path.of("src/test/resources/assistant/claude-double").toAbsolutePath();
        Files.writeString(command, "#!/bin/sh\nexec \"" + repaired + "\" \"$@\"\n");
        Files.setPosixFilePermissions(command, PosixFilePermissions.fromString("rwxr-xr-x"));
        return command;
    }

    private record Turn(String page, long conversation, long id) {
    }

    private static Turn send(Browser browser, String prompt) {
        return turn(browser.postForm(TURNS, Map.of("prompt", prompt)));
    }

    private static Turn send(Browser browser, String prompt, long conversation) {
        return turn(browser.postForm(TURNS + "?conversation=" + conversation, Map.of("prompt", prompt)));
    }

    /** Отправка ведёт на адрес Разговора с якорем Реплики (Р1). */
    private static Turn turn(Browser.Page sent) {
        assertThat(sent.status()).as("отправка — переадресация, а не отказ").isEqualTo(302);
        Matcher address = TURN_ADDRESS.matcher(sent.location());
        assertThat(address.find()).as(sent.location()).isTrue();
        return new Turn(address.group(1), Long.parseLong(address.group(2)), Long.parseLong(address.group(3)));
    }

    /** Страница Разговора, когда Реплика кончилась: перечитывается, пока стоит самообновление. */
    private static String finished(Browser browser, Turn turn) {
        Instant deadline = Instant.now().plus(PATIENCE);
        while (Instant.now().isBefore(deadline)) {
            String body = browser.get(turn.page()).body();
            if (!body.contains(REFRESH)) {
                return body;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("Реплика " + turn.id() + " не завершилась за " + PATIENCE);
    }

    private static Browser loggedIn(int port, TestAccounts.Account account) {
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        return browser;
    }

    /** Номер своего черновика с этим именем; зовётся под личностью его владельца. */
    private long draftNamed(String name) {
        return drafts.own().stream().filter(draft -> draft.originalName().equals(name))
                .findFirst().orElseThrow().id().value();
    }

    private static byte[] jpeg() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }

    /** PDF с этим числом пустых страниц A4. */
    private static byte[] pdf(int pages) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (int page = 0; page < pages; page++) {
                document.addPage(new PDPage(PDRectangle.A4));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }
}
