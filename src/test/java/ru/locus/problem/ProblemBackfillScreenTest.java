package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.TestLibrary;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.user.Role;

/**
 * Страница вычитки и список черновика дораспознавания (backfill-skill,
 * design.md, Р5, Р6): Улика — нынешние PDF Задачи, Задача названа
 * ссылкой, Разметки, строк сборки и снимка нет, «Записать текст Задаче»
 * ведёт в список с надписью, последний черновик — в Разговор.
 *
 * Черновик заводит сервис под личностью Администратора — так его заведёт
 * Помощник инструментом; дальше — запросы браузера теми полями, что шлёт
 * форма страницы.
 */
class ProblemBackfillScreenTest extends IntegrationTest {

    private static final String CONDITION = "Решите уравнение $x^2 = ⟦9⟧$.";
    private static final String SOLUTION = "Корни $x = \\pm 3$.";
    private static final String CONVERSATION = "/assistant?conversation=7";

    @LocalServerPort
    private int port;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    @Autowired
    private ProblemDraftService service;

    @Autowired
    private ProblemDraftRepository repository;

    @Autowired
    private ProblemService problems;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    private TestAccounts.Account administrator;
    private AssistantConversationId conversation;

    @BeforeEach
    void administratorLoggedIn() {
        administrator = accounts.settled(Role.ADMINISTRATOR);
        conversation = conversations.of(administrator);
        LoggedIn.inConversation(administrator, conversation);
    }

    @AfterEach
    void cleanUp() {
        testDrafts.clearProblemDrafts();
        LoggedIn.nobody();
    }

    /** Сценарий «Вычитка рядом с PDF Задачи». */
    @Test
    void pageShowsTheProblemPdfsAndNoMarkupOrSnapshot() {
        ProblemId problem = library.problemWithCondition(library.topic(), TestLibrary.renderablePdf(1));
        ProblemDraft draft = backfill(problem);

        Browser.Page page = browser().get(address(draft));

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body())
                .contains("Улика условия, страница 1")
                .contains("Улика решения, страница 1")
                .contains("Текст Задачи № " + problem.value())
                .contains("href=\"/problems/" + problem.value() + "?from=")
                .contains("Записать текст Задаче")
                .contains("<mark>9</mark>");
        assertThat(page.body())
                .doesNotContain("data-tab=\"markup\"")
                .doesNotContain("Сохранить снимком")
                .doesNotContain("Сохранить как Задачу")
                .doesNotContain("data-assembly-source")
                .doesNotContain("name=\"conditionDraft\"");
    }

    /** Форма без полей разметки и строк записывается: сервис принимает пустое (Р2). */
    @Test
    void draftIsWrittenFromTheFormWithoutMarkup() {
        ProblemDraft draft = backfill(library.problem(library.topic()));

        Browser.Page saved = browser().postForm(address(draft), fields(draft, "Решите $x^2 = 4$."));

        assertThat(saved.redirectsTo(address(draft) + "?tab=evidence")).isTrue();
        ProblemDraft written = service.draft(draft.id());
        assertThat(written.content().conditionText()).isEqualTo("Решите $x^2 = 4$.");
        assertThat(written.problem()).isEqualTo(draft.problem());
    }

    /** Сценарий «Возврат после записи». */
    @Test
    void writingLeadsToTheRemainingDraftsWithTheWrittenProblem() {
        ProblemId problem = library.problem(library.topic());
        ProblemDraft draft = backfill(problem);
        backfill(library.problem(library.topic()));
        Browser admin = browser();

        Browser.Page saved = admin.postForm(address(draft) + "/problem?from=" + encoded(CONVERSATION),
                fields(draft, CONDITION));

        assertThat(saved.status()).isEqualTo(302);
        assertThat(saved.location()).contains("/problems/intake?written=" + problem.value()
                + "&from=" + encoded(CONVERSATION));
        String list = admin.get(relative(saved)).body();
        assertThat(list).contains("Записан текст Задаче № " + problem.value())
                .contains("href=\"/problems/" + problem.value() + "?from=")
                .doesNotContain("Заведена Задача");
        Problem written = problems.problem(problem);
        assertThat(written.hasText()).isTrue();
        assertThat(written.text().condition()).isEqualTo("Решите уравнение $x^2 = 9$.");
    }

    /** Последний черновик дораспознавания ведёт в Разговор, как и прочие. */
    @Test
    void lastDraftLeadsToTheConversation() {
        ProblemDraft draft = backfill(library.problem(library.topic()));

        Browser.Page saved = browser().postForm(address(draft) + "/problem?from=" + encoded(CONVERSATION),
                fields(draft, CONDITION));

        assertThat(saved.redirectsTo(CONVERSATION)).isTrue();
    }

    /** Сценарий «Пометка в списке». */
    @Test
    void listNamesTheProblemOfTheDraft() {
        ProblemId problem = library.problem(library.topic());
        ProblemDraft draft = backfill(problem);

        assertThat(browser().get("/problems/intake").body())
                .contains("draft-" + draft.id().value())
                .contains("Текст Задачи № " + problem.value() + ": Решите уравнение");
    }

    private ProblemDraft backfill(ProblemId problem) {
        return service.createBackfill(problem, new ProblemDraftContent(null, CONDITION, SOLUTION, null, null,
                List.of("9 похоже на 8"), null, null, null, null), ProblemDraft.Editor.ASSISTANT);
    }

    /** Поля формы черновика дораспознавания: разметки и строк на странице нет. */
    private static List<Map.Entry<String, String>> fields(ProblemDraft draft, String condition) {
        return List.of(Map.entry("version", String.valueOf(draft.version())),
                Map.entry("conditionText", condition),
                Map.entry("solutionText", draft.content().solutionText()));
    }

    private static String address(ProblemDraft draft) {
        return "/problems/intake/" + draft.id().value();
    }

    private static String encoded(String address) {
        return java.net.URLEncoder.encode(address, StandardCharsets.UTF_8);
    }

    private static String relative(Browser.Page page) {
        return page.location().replaceFirst("^https?://[^/]+", "");
    }

    private Browser browser() {
        Browser browser = new Browser(port);
        browser.logIn(administrator.login(), administrator.password());
        return browser;
    }
}
