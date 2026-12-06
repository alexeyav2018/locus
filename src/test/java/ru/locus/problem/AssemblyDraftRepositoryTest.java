package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ru.locus.IntegrationTest;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.file.FileType;
import ru.locus.user.Role;
import ru.locus.user.UserId;

/**
 * Задача 2.2: хранение черновиков сборки — запись читается обратно, каждый
 * метод с владельцем отвечает только ему, а уборки удаляют черновики всех
 * и отдают одни имена файлов.
 *
 * Задача 2.5 conversation-owns-drafts: область Разговора отбирает только его
 * файлы; удаление по номерам, срок и старт файлов Разговора не трогают.
 *
 * Задача 2.1 problem-intake: черновик, на который ссылается строка сборки
 * Черновика Задачи, держится — его не удаляет ни удаление по номерам,
 * ни уборка по сроку.
 */
class AssemblyDraftRepositoryTest extends IntegrationTest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Autowired
    private AssemblyDraftRepository drafts;

    @Autowired
    private ProblemDraftRepository problemDrafts;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    private TestAccounts.Account aliceAccount;
    private UserId alice;
    private UserId bob;

    @BeforeEach
    void twoAdministrators() {
        aliceAccount = accounts.settled(Role.ADMINISTRATOR);
        alice = aliceAccount.id();
        bob = accounts.settled(Role.ADMINISTRATOR).id();
    }

    @AfterEach
    void removeProblemDrafts() {
        testDrafts.clearProblemDrafts();
    }

    @Test
    void createdDraftReadsBackForItsOwner() {
        String file = UUID.randomUUID().toString();
        AssemblyDraftId id = drafts.create(alice, null, "сборник.pdf", AssemblyDraft.Kind.PDF, FileType.PDF, 300,
                file, NOW);

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(id))).containsExactly(new AssemblyDraft(
                id, alice, Optional.empty(), Optional.empty(), "сборник.pdf", AssemblyDraft.Kind.PDF, FileType.PDF, 300, file, NOW));
    }

    @Test
    void conversationFileReadsBackWithItsConversation() {
        AssistantConversationId conversation = conversations.of(aliceAccount);
        AssemblyDraftId id = file(conversation, NOW);

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(id)))
                .extracting(AssemblyDraft::conversation)
                .containsExactly(Optional.of(conversation));
    }

    /** Номер файла сквозной по Разговору, у другого Разговора — свой (conversation-files, Р1). */
    @Test
    void conversationFilesAreNumberedWithinTheirConversation() {
        AssistantConversationId first = conversations.of(aliceAccount);
        AssistantConversationId second = conversations.of(aliceAccount);
        AssemblyDraftId one = file(first, NOW);
        AssemblyDraftId two = file(first, NOW);
        AssemblyDraftId other = file(second, NOW);
        AssemblyDraftId three = file(first, NOW);

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(one, two, three, other)))
                .extracting(AssemblyDraft::id, AssemblyDraft::number)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(one, Optional.of(1)),
                        org.assertj.core.groups.Tuple.tuple(two, Optional.of(2)),
                        org.assertj.core.groups.Tuple.tuple(other, Optional.of(1)),
                        org.assertj.core.groups.Tuple.tuple(three, Optional.of(3)));
    }

    @Test
    void anotherOwnersDraftIsNeitherFoundNorDeleted() {
        AssemblyDraftId alices = draft(alice, NOW);
        AssemblyDraftId bobs = draft(bob, NOW);

        assertThat(drafts.findByIds(bob, ConversationScope.all(), List.of(alices, bobs)))
                .extracting(AssemblyDraft::id).containsExactly(bobs);
        assertThat(drafts.deleteByIds(bob, List.of(alices))).as("чужой не удаляется").isEmpty();
        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(alices))).hasSize(1);
    }

    /** locus-mcp 4.1: список владельца — только его черновики, в порядке загрузки, а не идентификаторов. */
    @Test
    void ownerListsOnlyOwnDraftsInUploadOrder() {
        AssemblyDraftId later = draft(alice, NOW);
        AssemblyDraftId earlier = draft(alice, NOW.minus(1, ChronoUnit.HOURS));
        draft(bob, NOW);

        assertThat(drafts.findByOwner(alice, ConversationScope.all())).extracting(AssemblyDraft::id)
                .containsExactly(earlier, later);
    }

    /** ADR-0070: область одного Разговора — только его файлы, без файлов другого Разговора и черновиков формы. */
    @Test
    void conversationScopeSeesOnlyItsOwnFiles() {
        AssistantConversationId first = conversations.of(aliceAccount);
        AssistantConversationId second = conversations.of(aliceAccount);
        AssemblyDraftId inFirst = file(first, NOW);
        AssemblyDraftId inSecond = file(second, NOW);
        AssemblyDraftId form = draft(alice, NOW);

        assertThat(drafts.findByOwner(alice, ConversationScope.of(first))).extracting(AssemblyDraft::id)
                .containsExactly(inFirst);
        assertThat(drafts.findByIds(alice, ConversationScope.of(first), List.of(inFirst, inSecond, form)))
                .extracting(AssemblyDraft::id).containsExactly(inFirst);
        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(inFirst, inSecond, form)))
                .extracting(AssemblyDraft::id).containsExactly(inFirst, inSecond, form);
    }

    @Test
    void deletingByIdsReturnsTheFileNames() {
        String file = UUID.randomUUID().toString();
        AssemblyDraftId id = drafts.create(alice, null, "снимок.jpg", AssemblyDraft.Kind.IMAGE, FileType.JPEG, 1,
                file, NOW);

        assertThat(drafts.deleteByIds(alice, List.of(id))).containsExactly(file);
        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(id))).isEmpty();
    }

    /** ADR-0070: сборка Задачи не отнимает файл Разговора. */
    @Test
    void deletingByIdsLeavesConversationFiles() {
        AssemblyDraftId inConversation = file(conversations.of(aliceAccount), NOW);

        assertThat(drafts.deleteByIds(alice, List.of(inConversation))).isEmpty();
        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(inConversation))).hasSize(1);
    }

    @Test
    void sweepByAgeTakesEveryOwnerButOnlyOldDrafts() {
        AssemblyDraftId alicesOld = draft(alice, NOW.minus(2, ChronoUnit.DAYS));
        AssemblyDraftId bobsOld = draft(bob, NOW.minus(2, ChronoUnit.DAYS));
        AssemblyDraftId fresh = draft(alice, NOW);

        drafts.deleteCreatedBefore(NOW.minus(1, ChronoUnit.DAYS));

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(alicesOld, fresh)))
                .extracting(AssemblyDraft::id).containsExactly(fresh);
        assertThat(drafts.findByIds(bob, ConversationScope.all(), List.of(bobsOld))).isEmpty();
    }

    /** ADR-0070: срок — только у черновиков формы. */
    @Test
    void sweepByAgeLeavesOldConversationFiles() {
        AssemblyDraftId old = file(conversations.of(aliceAccount), NOW.minus(40, ChronoUnit.DAYS));

        drafts.deleteCreatedBefore(NOW.minus(1, ChronoUnit.DAYS));

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(old))).hasSize(1);
    }

    /** design.md conversation-owns-drafts, Р7: при старте уходят черновики формы, файлы Разговоров остаются. */
    @Test
    void startupSweepTakesFormDraftsOnly() {
        AssemblyDraftId alices = draft(alice, NOW);
        AssemblyDraftId bobs = draft(bob, NOW);
        AssemblyDraftId inConversation = file(conversations.of(aliceAccount), NOW);

        assertThat(drafts.deleteFormDrafts()).hasSizeGreaterThanOrEqualTo(2);

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(alices, inConversation)))
                .extracting(AssemblyDraft::id).containsExactly(inConversation);
        assertThat(drafts.findByIds(bob, ConversationScope.all(), List.of(bobs))).isEmpty();
    }

    @Test
    void fileNamesNameEveryKeptFile() {
        String form = UUID.randomUUID().toString();
        String inConversation = UUID.randomUUID().toString();
        drafts.create(alice, null, "снимок.png", AssemblyDraft.Kind.IMAGE, FileType.PNG, 1, form, NOW);
        drafts.create(alice, conversations.of(aliceAccount), "лист.png", AssemblyDraft.Kind.IMAGE, FileType.PNG, 1,
                inConversation, NOW);

        assertThat(drafts.fileNames()).contains(form, inConversation);
    }

    @Test
    void draftHeldByAProblemDraftIsNotDeletedByIds() {
        AssemblyDraftId held = draft(alice, NOW);
        AssemblyDraftId free = draft(alice, NOW);
        holdBy(held);

        drafts.deleteByIds(alice, List.of(held, free));

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(held, free)))
                .extracting(AssemblyDraft::id).containsExactly(held);
    }

    @Test
    void draftHeldByAProblemDraftOutlivesTheSweepByAge() {
        AssemblyDraftId held = draft(alice, NOW.minus(2, ChronoUnit.DAYS));
        AssemblyDraftId free = draft(alice, NOW.minus(2, ChronoUnit.DAYS));
        holdBy(held);

        drafts.deleteCreatedBefore(NOW.minus(1, ChronoUnit.DAYS));

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(held, free)))
                .extracting(AssemblyDraft::id).containsExactly(held);
    }

    @Test
    void draftIsFreedOnceItsProblemDraftIsGone() {
        AssemblyDraftId held = draft(alice, NOW.minus(2, ChronoUnit.DAYS));
        holdBy(held);
        testDrafts.clearProblemDrafts();

        drafts.deleteCreatedBefore(NOW.minus(1, ChronoUnit.DAYS));

        assertThat(drafts.findByIds(alice, ConversationScope.all(), List.of(held))).isEmpty();
    }

    private void holdBy(AssemblyDraftId draft) {
        problemDrafts.create(alice, conversations.of(aliceAccount), null, new ProblemDraftContent(null, "", "",
                        new PdfAssemblyOrder(List.of(new PdfAssemblyOrder.Line(draft, 1, 1))),
                        null, null, null, null, null, null),
                ProblemDraft.Editor.ASSISTANT, NOW);
    }

    private AssemblyDraftId draft(UserId owner, Instant createdAt) {
        return drafts.create(owner, null, "снимок.png", AssemblyDraft.Kind.IMAGE, FileType.PNG, 1,
                UUID.randomUUID().toString(), createdAt);
    }

    private AssemblyDraftId file(AssistantConversationId conversation, Instant createdAt) {
        return drafts.create(alice, conversation, "лист.png", AssemblyDraft.Kind.IMAGE, FileType.PNG, 1,
                UUID.randomUUID().toString(), createdAt);
    }
}
