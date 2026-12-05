package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestClock;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.user.Role;

/**
 * Задача 2.5 conversation-owns-drafts: Черновик Задачи и файл Разговора
 * живут, пока жив Разговор (ADR-0070, заменяет ADR-0059). Ни срок,
 * ни перезапуск их не уносят; при старте уходят только черновики формы
 * и файлы рабочей папки без строки (design.md, Р7).
 */
class DraftsLiveWithTheConversationTest extends IntegrationTest {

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
    private TestAccounts accounts;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    @Autowired
    private TestClock clock;

    @Autowired
    @Qualifier("assemblyDraftsClearedOnStartup")
    private ApplicationRunner startupCleanup;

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
        clock.reset();
        testDrafts.clearProblemDrafts();
        LoggedIn.nobody();
    }

    /** Спека problem-pdf-assembly, «Старый черновик под Черновиком Задачи». */
    @Test
    void conversationFileOutlivesTheSweepByAge() throws IOException {
        clock.shift(Duration.ofDays(-40));
        AssemblyDraft photo = photo();
        clock.reset();

        assemblyService.sweep();

        assertThat(exists(photo)).isTrue();
        assertThat(fileOf(photo)).exists();
    }

    /** Спека problem-intake, «Давний черновик». */
    @Test
    void problemDraftHasNoTermOfItsOwn() throws IOException {
        AssemblyDraft photo = photo();
        clock.shift(Duration.ofDays(-30));
        ProblemDraft draft = service.create(withLine(photo), ProblemDraft.Editor.ASSISTANT);
        clock.reset();

        assertThat(service.drafts()).extracting(ProblemDraft::id).containsExactly(draft.id());
    }

    /** Спека problem-intake, «После перезапуска»; problem-pdf-assembly, «Черновик после перезапуска». */
    @Test
    void restartKeepsConversationDraftsAndFiles() throws Exception {
        AssemblyDraft photo = photo();
        ProblemDraft draft = service.create(withLine(photo), ProblemDraft.Editor.ASSISTANT);

        startupCleanup.run(new DefaultApplicationArguments());

        assertThat(service.draft(draft.id())).isEqualTo(draft);
        assertThat(exists(photo)).isTrue();
        assertThat(fileOf(photo)).exists();
        assertThat(service.evidence(draft).refusal()).as("Улика собирается по тому же файлу").isNull();
    }

    /** Спека problem-pdf-assembly, «Черновик после перезапуска»: черновика формы и файла без строки нет. */
    @Test
    void restartTakesFormDraftsAndFilesWithoutARow() throws Exception {
        AssemblyDraft form = assemblyService.upload("снимок.png",
                new ByteArrayInputStream(AssemblyDraftServiceTest.png()));
        Path stray = properties.directory().resolve(UUID.randomUUID().toString());
        Files.write(stray, new byte[] {1, 2, 3});

        startupCleanup.run(new DefaultApplicationArguments());

        assertThat(exists(form)).isFalse();
        assertThat(fileOf(form)).doesNotExist();
        assertThat(stray).doesNotExist();
    }

    private AssemblyDraft photo() throws IOException {
        return assemblyService.attach(conversation, List.of(new AssemblyDraftService.Source("снимок.png",
                new ByteArrayInputStream(AssemblyDraftServiceTest.png())))).getFirst();
    }

    private static ProblemDraftContent withLine(AssemblyDraft photo) {
        return new ProblemDraftContent(null, "", "",
                new PdfAssemblyOrder(List.of(new PdfAssemblyOrder.Line(photo.id(), 1, 1))),
                null, null, null, null, null, null);
    }

    private boolean exists(AssemblyDraft draft) {
        return !assemblyDrafts.findByIds(administrator.id(), ConversationScope.all(), List.of(draft.id())).isEmpty();
    }

    private Path fileOf(AssemblyDraft draft) {
        return properties.directory().resolve(draft.fileName());
    }
}
