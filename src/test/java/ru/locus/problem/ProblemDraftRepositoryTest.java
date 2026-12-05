package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ru.locus.IntegrationTest;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.TestLibrary;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.dictionary.CharacteristicId;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.file.FileType;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.Role;
import ru.locus.user.UserId;

/**
 * Задача 1.3: хранение Черновиков Задачи — запись читается обратно всеми
 * частями в их порядке, версия растёт с каждой записью, а запись по старой
 * версии ничего не меняет.
 *
 * Задача 2.5 conversation-owns-drafts: черновик принадлежит Разговору,
 * область одного Разговора не видит черновиков другого; срока у черновика
 * больше нет.
 *
 * Черновики, оставленные тестом, убираются после каждого: строка сборки
 * держит Черновик сборки ключом.
 */
class ProblemDraftRepositoryTest extends IntegrationTest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    private static final ConversationScope ALL = ConversationScope.all();

    @Autowired
    private ProblemDraftRepository drafts;

    @Autowired
    private AssemblyDraftRepository assemblyDrafts;

    @Autowired
    private ProblemRepository problems;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    private TestAccounts.Account aliceAccount;
    private UserId alice;
    private UserId bob;
    private AssistantConversationId aliceTalk;
    private AssistantConversationId bobTalk;

    @BeforeEach
    void twoAdministrators() {
        aliceAccount = accounts.settled(Role.ADMINISTRATOR);
        TestAccounts.Account bobAccount = accounts.settled(Role.ADMINISTRATOR);
        alice = aliceAccount.id();
        bob = bobAccount.id();
        aliceTalk = conversations.of(aliceAccount);
        bobTalk = conversations.of(bobAccount);
    }

    @AfterEach
    void removeDrafts() {
        testDrafts.clearProblemDrafts();
    }

    @Test
    void createdDraftReadsBackWithEveryPartInOrder() {
        AssemblyDraftId photo = photo(alice);
        AssemblyDraftId book = photo(alice);
        TaxonomyNodeId second = library.topic();
        TaxonomyNodeId first = library.topic();
        SolutionMethodId method = library.method();
        CharacteristicId characteristic = library.characteristic();
        ProblemDraftContent content = new ProblemDraftContent(
                ExamPart.SECOND,
                "$\\log_2 ⟦8⟧ = 3$",
                "Решение ⟦так⟧",
                new PdfAssemblyOrder(List.of(
                        new PdfAssemblyOrder.Line(photo, 1, 1, new CropFrame(0.1, 0.2, 0.5, 0.3)),
                        new PdfAssemblyOrder.Line(book, 2, 4))),
                new PdfAssemblyOrder(List.of(new PdfAssemblyOrder.Line(photo, 1, 1, new CropFrame(0, 0.5, 1, 0.5)))),
                List.of("8 похоже на 9", "не видно слова"),
                List.of(second, first),
                List.of(method),
                List.of(characteristic),
                List.of("Метод рационализации", "Замена переменной"));

        ProblemDraftId id = drafts.create(alice, aliceTalk, null, content, ProblemDraft.Editor.ASSISTANT, NOW);

        assertThat(drafts.find(alice, ALL, id)).hasValue(
                new ProblemDraft(id, alice, aliceTalk, Optional.empty(), content, 0, ProblemDraft.Editor.ASSISTANT, NOW, NOW));
    }

    @Test
    void emptyDraftReadsBackEmpty() {
        ProblemDraftContent empty = empty();

        ProblemDraftId id = drafts.create(alice, aliceTalk, null, empty, ProblemDraft.Editor.ASSISTANT, NOW);

        assertThat(drafts.find(alice, ALL, id)).get().extracting(ProblemDraft::content).isEqualTo(empty);
    }

    @Test
    void writeWithTheReadVersionReplacesTheContentAndRaisesTheVersion() {
        AssemblyDraftId photo = photo(alice);
        ProblemDraftId id = drafts.create(alice, aliceTalk, null, withLine(photo, "старое"), ProblemDraft.Editor.ASSISTANT, NOW);
        Instant later = NOW.plus(1, ChronoUnit.HOURS);
        ProblemDraftContent next = new ProblemDraftContent(ExamPart.FIRST, "новое", "", null, null, null,
                List.of(library.topic()), null, null, null);

        OptionalLong version = drafts.write(alice, ALL, id, 0, next, ProblemDraft.Editor.OWNER, later);

        assertThat(version).hasValue(1);
        assertThat(drafts.find(alice, ALL, id)).hasValue(
                new ProblemDraft(id, alice, aliceTalk, Optional.empty(), next, 1, ProblemDraft.Editor.OWNER, later, NOW));
        assertThat(drafts.write(alice, ALL, id, 1, next, ProblemDraft.Editor.ASSISTANT, later)).hasValue(2);
    }

    @Test
    void backfillDraftKeepsItsProblemThroughWrites() {
        ProblemId problem = library.problem(library.topic());
        ProblemDraftId id = drafts.create(alice, aliceTalk, problem, empty(), ProblemDraft.Editor.ASSISTANT, NOW);

        drafts.write(alice, ALL, id, 0, withLine(photo(alice), "текст"), ProblemDraft.Editor.OWNER, NOW);

        assertThat(drafts.find(alice, ALL, id).orElseThrow().problem()).hasValue(problem);
        assertThat(drafts.create(alice, aliceTalk, null, empty(), ProblemDraft.Editor.ASSISTANT, NOW))
                .satisfies(plain -> assertThat(drafts.find(alice, ALL, plain).orElseThrow().problem()).isEmpty());
    }

    @Test
    void deletedProblemTakesItsBackfillDrafts() {
        ProblemId problem = library.problem(library.topic());
        ProblemDraftId id = drafts.create(alice, aliceTalk, problem, empty(), ProblemDraft.Editor.ASSISTANT, NOW);

        problems.delete(problem);

        assertThat(drafts.find(alice, ALL, id)).isEmpty();
    }

    @Test
    void writeWithAnOldVersionChangesNothing() {
        ProblemDraftId id = drafts.create(alice, aliceTalk, null, withLine(photo(alice), "первое"), ProblemDraft.Editor.ASSISTANT, NOW);
        drafts.write(alice, ALL, id, 0, withLine(photo(alice), "учитель"), ProblemDraft.Editor.OWNER, NOW);
        ProblemDraft written = drafts.find(alice, ALL, id).orElseThrow();

        OptionalLong stale = drafts.write(alice, ALL, id, 0, empty(), ProblemDraft.Editor.ASSISTANT, NOW.plusSeconds(60));

        assertThat(stale).isEmpty();
        assertThat(drafts.find(alice, ALL, id)).hasValue(written);
    }

    @Test
    void anotherOwnersDraftIsNeitherFoundNorWrittenNorDeleted() {
        ProblemDraftId alices = drafts.create(alice, aliceTalk, null, withLine(photo(alice), "А"), ProblemDraft.Editor.ASSISTANT, NOW);
        ProblemDraft before = drafts.find(alice, ALL, alices).orElseThrow();

        assertThat(drafts.find(bob, ALL, alices)).isEmpty();
        assertThat(drafts.findByOwner(bob, ALL)).isEmpty();
        assertThat(drafts.write(bob, ALL, alices, 0, empty(), ProblemDraft.Editor.OWNER, NOW)).isEmpty();
        assertThat(drafts.delete(bob, ALL, alices, 0)).isFalse();
        assertThat(drafts.find(alice, ALL, alices)).hasValue(before);
    }

    @Test
    void ownerListsOwnDraftsInCreationOrder() {
        ProblemDraftId later = drafts.create(alice, aliceTalk, null, empty(), ProblemDraft.Editor.ASSISTANT, NOW);
        ProblemDraftId earlier = drafts.create(alice, aliceTalk, null, empty(), ProblemDraft.Editor.ASSISTANT, NOW.minusSeconds(60));
        drafts.create(bob, bobTalk, null, empty(), ProblemDraft.Editor.ASSISTANT, NOW);

        assertThat(drafts.findByOwner(alice, ALL)).extracting(ProblemDraft::id).containsExactly(earlier, later);
    }

    @Test
    void deleteNeedsTheReadVersion() {
        ProblemDraftId id = drafts.create(alice, aliceTalk, null, withLine(photo(alice), "у"), ProblemDraft.Editor.ASSISTANT, NOW);
        drafts.write(alice, ALL, id, 0, empty(), ProblemDraft.Editor.OWNER, NOW);

        assertThat(drafts.delete(alice, ALL, id, 0)).as("старая версия не удаляет").isFalse();
        assertThat(drafts.delete(alice, ALL, id, 1)).isTrue();
        assertThat(drafts.find(alice, ALL, id)).isEmpty();
    }

    /** ADR-0070: область одного Разговора не видит, не пишет и не удаляет черновик другого. */
    @Test
    void anotherConversationsDraftIsNeitherFoundNorWrittenNorDeleted() {
        AssistantConversationId other = conversations.of(aliceAccount);
        ProblemDraftId id = drafts.create(alice, aliceTalk, null, empty(), ProblemDraft.Editor.ASSISTANT, NOW);
        ConversationScope elsewhere = ConversationScope.of(other);

        assertThat(drafts.find(alice, elsewhere, id)).isEmpty();
        assertThat(drafts.findByOwner(alice, elsewhere)).isEmpty();
        assertThat(drafts.write(alice, elsewhere, id, 0, empty(), ProblemDraft.Editor.ASSISTANT, NOW)).isEmpty();
        assertThat(drafts.delete(alice, elsewhere, id, 0)).isFalse();
        assertThat(drafts.find(alice, ConversationScope.of(aliceTalk), id)).isPresent();
        assertThat(drafts.findByOwner(alice, ConversationScope.of(aliceTalk))).extracting(ProblemDraft::id)
                .containsExactly(id);
    }

    private ProblemDraftContent withLine(AssemblyDraftId photo, String condition) {
        return new ProblemDraftContent(null, condition, "", new PdfAssemblyOrder(List.of(
                new PdfAssemblyOrder.Line(photo, 1, 1))), null, null, null, null, null, null);
    }

    private static ProblemDraftContent empty() {
        return new ProblemDraftContent(null, "", "", null, null, null, null, null, null, null);
    }

    private AssemblyDraftId photo(UserId owner) {
        return assemblyDrafts.create(owner, aliceTalk, "лист.jpg", AssemblyDraft.Kind.IMAGE, FileType.JPEG, 1,
                UUID.randomUUID().toString(), NOW);
    }
}
