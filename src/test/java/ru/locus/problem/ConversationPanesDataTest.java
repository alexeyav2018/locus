package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
        List<ConversationFile> shown = assistant.files(first).orElseThrow();

        assertThat(shown).extracting(ConversationFile::number).containsExactly(1, 2);
        assertThat(shown).extracting(ConversationFile::name).containsExactly("лист.png", "решение.png");
        assertThat(shown).extracting(ConversationFile::pages).containsExactly(1, 1);
        assertThat(shown.getFirst().preview()).matches("/problems/drafts/\\d+/pages/1");
        assertThat(assistant.files(second).orElseThrow()).extracting(ConversationFile::name)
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
        assertThat(assistant.files(first).orElseThrow()).isEmpty();
    }

    /** У Учителя без роли Администратора нет ни панели файлов, ни очереди вычитки. */
    @Test
    void teacherHasNoFilesPaneAndNoQueue() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        AssistantConversationId own = conversations.withTurn(teacher, "найди задачи на Виета");
        LoggedIn.as(teacher);

        assertThat(assistant.files(own)).isEmpty();
        assertThat(assistant.awaitingReview(own)).isEmpty();
        assertThat(assistant.conversations()).extracting(ListedConversation::drafts).containsExactly(0);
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
