package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.TestLibrary;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.assistant.AssistantService;
import ru.locus.assistant.AwaitingReview;
import ru.locus.assistant.ConversationContent;
import ru.locus.assistant.ConversationFile;
import ru.locus.assistant.ConversationFiles;
import ru.locus.assistant.ListedConversation;
import ru.locus.user.Role;

/**
 * Задача 2.4 assistant-three-panes: данные панелей страницы Помощника —
 * число черновиков в списке Разговоров, «Вычитать черновики: N» по
 * показанному Разговору и файлы Разговора — берутся только из Разговора
 * своего учителя (design.md, Р5–Р7; личный контур, ADR-0027).
 */
class ConversationPanesDataTest extends IntegrationTest {

    private static final String CONDITION = "Найдите $x$, если $\\log_2 8 = x$.";
    private static final String SOLUTION = "По определению $x = 3$.";

    @Autowired
    private AssistantService assistant;

    @Autowired
    private ProblemDraftService drafts;

    @Autowired
    private AssemblyDraftService assemblyService;

    @Autowired
    private ConversationContent contents;

    @Autowired
    private ConversationFiles files;

    @Autowired
    private TestLibrary library;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    @Autowired
    private JdbcTemplate jdbc;

    @LocalServerPort
    private int port;

    private TestAccounts.Account administrator;
    private AssistantConversationId first;
    private AssistantConversationId second;

    /** У Администратора два Разговора: в первом два черновика и два файла, во втором — один черновик. */
    @BeforeEach
    void twoConversations() throws IOException {
        administrator = accounts.settled(Role.ADMINISTRATOR);
        first = conversations.withTurn(administrator, "заведи задачи с листа");
        second = conversations.withTurn(administrator, "ещё один лист");
        LoggedIn.inConversation(administrator, first);
        AssemblyDraft photo = photo(first, "лист.png");
        photo(first, "решение.png");
        drafts.create(content(photo), ProblemDraft.Editor.ASSISTANT);
        drafts.create(content(photo), ProblemDraft.Editor.ASSISTANT);
        LoggedIn.inConversation(administrator, second);
        drafts.create(content(photo(second, "другой.png")), ProblemDraft.Editor.ASSISTANT);
        LoggedIn.as(administrator);
    }

    @AfterEach
    void cleanUp() {
        testDrafts.clearProblemDrafts();
        LoggedIn.nobody();
    }

    @Test
    void conversationListCountsDraftsOfEachConversation() {
        Map<AssistantConversationId, Integer> counts = assistant.conversations().stream()
                .collect(Collectors.toMap(listed -> listed.summary().id(), ListedConversation::drafts));

        assertThat(counts).containsEntry(first, 2).containsEntry(second, 1);
    }

    @Test
    void awaitingReviewCountsOnlyTheShownConversation() {
        AwaitingReview.Queue firstQueue = assistant.awaitingReview(first).orElseThrow();
        AwaitingReview.Queue secondQueue = assistant.awaitingReview(second).orElseThrow();

        assertThat(firstQueue.count()).isEqualTo(2);
        assertThat(firstQueue.address()).isEqualTo("/problems/intake?conversation=" + first.value());
        assertThat(secondQueue.count()).isEqualTo(1);
    }

    @Test
    void filesOfTheShownConversationGoByNumber() {
        List<ConversationFile> shown = assistant.files(Optional.of(first)).orElseThrow();

        assertThat(shown).extracting(ConversationFile::number).containsExactly(1, 2);
        assertThat(shown).extracting(ConversationFile::name).containsExactly("лист.png", "решение.png");
        assertThat(shown).extracting(ConversationFile::pages).containsExactly(1, 1);
        assertThat(shown.getFirst().preview()).matches("/problems/drafts/\\d+/pages/1");
        assertThat(assistant.files(Optional.of(second)).orElseThrow()).extracting(ConversationFile::name)
                .containsExactly("другой.png");
    }

    /** Изоляция: чужой Разговор не даёт ни черновиков, ни файлов, ни очереди. */
    @Test
    void foreignConversationGivesNothing() {
        TestAccounts.Account other = accounts.settled(Role.ADMINISTRATOR);

        assertThat(contents.held(other.id(), List.of(first, second))).isEmpty();
        assertThat(files.files(other.id(), first)).isEmpty();

        LoggedIn.as(other);
        assertThat(assistant.conversations()).extracting(listed -> listed.summary().id())
                .doesNotContain(first, second);
        assertThat(assistant.awaitingReview(first).orElseThrow().count()).isZero();
        assertThat(assistant.files(Optional.of(first)).orElseThrow()).isEmpty();
    }

    /** У Учителя без роли Администратора нет ни панели файлов, ни очереди вычитки. */
    @Test
    void teacherHasNoFilesPaneAndNoQueue() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        AssistantConversationId own = conversations.withTurn(teacher, "найди задачи на Виета");
        LoggedIn.as(teacher);

        assertThat(assistant.files(Optional.of(own))).isEmpty();
        assertThat(assistant.files(Optional.empty())).isEmpty();
        assertThat(assistant.awaitingReview(own)).isEmpty();
        assertThat(assistant.conversations()).extracting(ListedConversation::drafts).containsExactly(0);
    }

    /**
     * Сценарии «Название и число черновиков», «Файлы Разговора» и «Черновики
     * этого Разговора» на странице: панель Разговоров с названием, датой
     * и «черновиков: N», отметка показанного, файлы по номеру с просмотром,
     * «Вычитать черновики: 2» только по показанному Разговору.
     */
    @Test
    void pageShowsTheThreePanesOfTheShownConversation() {
        jdbc.update("UPDATE assistant_conversation SET title = ? WHERE id = ?", "Лист по логарифмам", first.value());
        String shown = "/assistant?conversation=" + first.value();

        String page = browser(administrator).get(shown).body();

        assertThat(page).contains("assistant-pane--conversations").contains("assistant-pane--dialog")
                .contains("assistant-pane--files")
                .contains(">Лист по логарифмам<").contains("черновиков: 2")
                .contains(">ещё один лист<").contains("черновиков: 1")
                .containsPattern("href=\"" + Pattern.quote(shown) + "\"[^>]*aria-current=\"page\"")
                .containsPattern("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}");
        assertThat(page).contains("1 · лист.png").contains("2 · решение.png").contains("страниц: 1")
                .containsPattern("<img src=\"/problems/drafts/\\d+/pages/1\"")
                .doesNotContain("другой.png")
                .contains("Файлы (2)");
        assertThat(page).contains("Вычитать черновики: 2").doesNotContain("Вычитать черновики: 3")
                .contains("/problems/intake?conversation=" + first.value());
    }

    /**
     * Сценарии «Узкий экран», «Панель по кнопке» и «Пустой Разговор»: кнопки
     * ведут адресом с {@code pane}, открытая панель — в {@code data-pane}
     * с «К разговору»; неизвестное значение — как без него.
     */
    @Test
    void paneButtonsOpenPanesByAddress() {
        Browser admin = browser(administrator);
        String shown = "/assistant?conversation=" + first.value();

        String dialog = admin.get(shown).body();
        assertThat(dialog).doesNotContain("data-pane=")
                .contains("href=\"" + shown + "&amp;pane=conversations\"")
                .contains("href=\"" + shown + "&amp;pane=files\"");

        String opened = admin.get(shown + "&pane=conversations").body();
        assertThat(opened).contains("data-pane=\"conversations\"").contains("К разговору")
                .contains("href=\"" + shown + "\"");
        assertThat(admin.get(shown + "&pane=files").body()).contains("data-pane=\"files\"");
        assertThat(admin.get(shown + "&pane=chto-to").body()).doesNotContain("data-pane=");

        String fresh = admin.get("/assistant?new=true").body();
        assertThat(fresh).contains("assistant-pane--files").contains("Файлов нет").contains("Файлы (0)")
                .doesNotContain("Вычитать черновики");
    }

    /** Сценарий «Широкий экран Учителя»: у Учителя панели и кнопки файлов нет, pane=files — диалог. */
    @Test
    void teacherHasNoFilesPaneOnThePage() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        AssistantConversationId own = conversations.withTurn(teacher, "найди задачи на Виета");
        String shown = "/assistant?conversation=" + own.value();
        Browser browser = browser(teacher);

        String page = browser.get(shown).body();
        assertThat(page).contains("assistant-pane--conversations").contains("найди задачи на Виета")
                .doesNotContain("assistant-pane--files").doesNotContain("Файлы (")
                .doesNotContain("pane=files").doesNotContain("Вычитать черновики");
        assertThat(browser.get(shown + "&pane=files").body()).doesNotContain("data-pane=");
    }

    private Browser browser(TestAccounts.Account account) {
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        return browser;
    }

    private ProblemDraftContent content(AssemblyDraft photo) {
        PdfAssemblyOrder whole = new PdfAssemblyOrder(List.of(new PdfAssemblyOrder.Line(photo.id(), 1, 1)));
        return new ProblemDraftContent(ExamPart.SECOND, CONDITION, SOLUTION, whole, null, List.of(),
                List.of(library.topic()), List.of(library.method()), List.of(), List.of());
    }

    private AssemblyDraft photo(AssistantConversationId conversation, String name) throws IOException {
        return assemblyService.attach(conversation, List.of(new AssemblyDraftService.Source(name,
                new ByteArrayInputStream(AssemblyDraftServiceTest.png())))).getFirst();
    }
}
