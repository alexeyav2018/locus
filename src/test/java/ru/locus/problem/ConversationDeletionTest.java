package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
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
import ru.locus.assistant.AssistantConversationNotFoundException;
import ru.locus.assistant.AssistantRepository;
import ru.locus.assistant.AssistantService;
import ru.locus.assistant.ConversationContent;
import ru.locus.user.Role;

/**
 * Задача 4.4 conversation-owns-drafts: удаление Разговора уносит его
 * Черновики Задачи и файлы — строки и файлы на диске, — а Задачи,
 * заведённые в нём, остаются (ADR-0070; спека {@code assistant-chat},
 * «Учитель удаляет Разговор»; design.md, Р4).
 */
class ConversationDeletionTest extends IntegrationTest {

    private static final String CONDITION = "Найдите $x$, если $\\log_2 8 = x$.";
    private static final String SOLUTION = "По определению $x = 3$.";

    @Autowired
    private AssistantService assistant;

    @Autowired
    private AssistantRepository conversationsRepository;

    @Autowired
    private ProblemDraftService service;

    @Autowired
    private ProblemDraftRepository problemDrafts;

    @Autowired
    private AssemblyDraftService assemblyService;

    @Autowired
    private AssemblyDraftRepository assemblyDrafts;

    @Autowired
    private AssemblyDraftProperties properties;

    @Autowired
    private ProblemService problems;

    @Autowired
    private TestLibrary library;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    private TestAccounts.Account administrator;
    private AssistantConversationId conversation;

    @BeforeEach
    void administratorInAConversation() {
        administrator = accounts.settled(Role.ADMINISTRATOR);
        conversation = conversations.of(administrator);
        LoggedIn.inConversation(administrator, conversation);
    }

    @AfterEach
    void cleanUp() {
        testDrafts.clearProblemDrafts();
        LoggedIn.nobody();
    }

    /** Сценарий «Подтверждение называет несохранённое». */
    @Test
    void heldNamesDraftsAndFilesOfThisConversationOnly() throws IOException {
        AssemblyDraft photo = photo(conversation);
        service.create(content(photo), ProblemDraft.Editor.ASSISTANT);
        service.create(content(photo), ProblemDraft.Editor.ASSISTANT);
        AssistantConversationId other = conversations.of(administrator);
        photo(other);
        LoggedIn.as(administrator);

        assertThat(assistant.held(conversation)).isEqualTo(new ConversationContent.Held(2, 1));
        assertThat(assistant.held(other)).isEqualTo(new ConversationContent.Held(0, 1));
    }

    /** Сценарий «Удаление уносит черновики и файлы, но не Задачи». */
    @Test
    void deletionTakesDraftsAndFilesButLeavesTheProblem() throws IOException {
        AssemblyDraft photo = photo(conversation);
        ProblemDraft saved = service.create(content(photo), ProblemDraft.Editor.ASSISTANT);
        ProblemId problem = service.save(saved.id(), saved.version(), ProblemDraftService.Kind.TEXT);
        ProblemDraft unsaved = service.create(content(photo), ProblemDraft.Editor.ASSISTANT);
        AssistantConversationId other = conversations.of(administrator);
        AssemblyDraft otherPhoto = photo(other);
        LoggedIn.as(administrator);

        assistant.deleteConversation(conversation);

        assertThat(conversationsRepository.findConversation(administrator.id(), conversation)).isEmpty();
        assertThat(problemDrafts.find(administrator.id(), ConversationScope.all(), unsaved.id())).isEmpty();
        assertThat(exists(photo)).isFalse();
        assertThat(fileOf(photo)).doesNotExist();
        assertThat(problems.problem(problem).hasText()).as("Задача на месте").isTrue();
        assertThat(exists(otherPhoto)).as("файл другого Разговора на месте").isTrue();
        assertThat(fileOf(otherPhoto)).exists();
    }

    /** Сценарий «Чужой Разговор»: удаляется как несуществующий, и всё на месте. */
    @Test
    void foreignConversationIsNotFoundAndStays() throws IOException {
        AssemblyDraft photo = photo(conversation);
        ProblemDraft draft = service.create(content(photo), ProblemDraft.Editor.ASSISTANT);
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));

        assertThatThrownBy(() -> assistant.deleteConversation(conversation))
                .isInstanceOf(AssistantConversationNotFoundException.class);
        assertThatThrownBy(() -> assistant.held(conversation))
                .isInstanceOf(AssistantConversationNotFoundException.class);

        assertThat(conversationsRepository.findConversation(administrator.id(), conversation)).isPresent();
        assertThat(problemDrafts.find(administrator.id(), ConversationScope.all(), draft.id())).isPresent();
        assertThat(exists(photo)).isTrue();
        assertThat(fileOf(photo)).exists();
    }

    private ProblemDraftContent content(AssemblyDraft photo) {
        PdfAssemblyOrder whole = new PdfAssemblyOrder(List.of(new PdfAssemblyOrder.Line(photo.id(), 1, 1)));
        return new ProblemDraftContent(ExamPart.SECOND, CONDITION, SOLUTION, whole, null, List.of(),
                List.of(library.topic()), List.of(library.method()), List.of(), List.of());
    }

    private AssemblyDraft photo(AssistantConversationId owner) throws IOException {
        return assemblyService.attach(owner, List.of(new AssemblyDraftService.Source("лист.png",
                new ByteArrayInputStream(AssemblyDraftServiceTest.png())))).getFirst();
    }

    private boolean exists(AssemblyDraft draft) {
        return !assemblyDrafts.findByIds(administrator.id(), ConversationScope.all(), List.of(draft.id())).isEmpty();
    }

    private Path fileOf(AssemblyDraft draft) {
        return properties.directory().resolve(draft.fileName());
    }
}
