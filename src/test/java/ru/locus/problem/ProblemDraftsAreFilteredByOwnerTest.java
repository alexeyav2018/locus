package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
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
import ru.locus.assistant.AssistantConversationId;
import ru.locus.user.Role;

/**
 * Задача 3.5 problem-intake: Черновик Задачи — собственность загрузившего
 * (ADR-0059), и глазами второго Администратора его нет. Б не читает,
 * не пишет, не сохраняет и не удаляет черновик А, и отказ тот же, что
 * на несуществующий; строка по Черновику сборки А в черновике Б отклонена
 * сервисом (составной ключ базы — в {@code OwnerIsRequiredByProblemDraftsTest}).
 */
class ProblemDraftsAreFilteredByOwnerTest extends IntegrationTest {

    private static final ProblemDraftId MISSING = new ProblemDraftId(Long.MAX_VALUE);

    @Autowired
    private ProblemDraftService service;

    @Autowired
    private ProblemDraftRepository repository;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    @Autowired
    private AssemblyDraftService assemblyDrafts;

    @Autowired
    private TestAccounts accounts;

    private TestAccounts.Account alice;
    private TestAccounts.Account bob;
    private AssemblyDraft alicesPhoto;
    private ProblemDraft alicesDraft;

    @BeforeEach
    void aliceDrafts() throws IOException {
        alice = accounts.settled(Role.ADMINISTRATOR);
        AssistantConversationId talk = conversations.of(alice);
        LoggedIn.inConversation(alice, talk);
        alicesPhoto = photo(talk);
        alicesDraft = service.create(new ProblemDraftContent(null, "Условие А", "Решение А", whole(alicesPhoto),
                null, null, null, null, null, null), ProblemDraft.Editor.ASSISTANT);
        bob = accounts.settled(Role.ADMINISTRATOR);
        LoggedIn.as(bob);
    }

    @AfterEach
    void cleanUp() {
        testDrafts.clearProblemDrafts();
        LoggedIn.nobody();
    }

    @Test
    void bobDoesNotSeeAlicesDraft() {
        assertThat(service.drafts()).isEmpty();
        assertSameRefusal(() -> service.draft(alicesDraft.id()), () -> service.draft(MISSING));
    }

    @Test
    void bobCannotWriteSaveOrDeleteAlicesDraft() {
        ProblemDraftChange change = new ProblemDraftChange(null, "Условие Б", null, null, null, null, null, null,
                null, null);

        assertSameRefusal(() -> service.write(alicesDraft.id(), alicesDraft.version(), change,
                        ProblemDraft.Editor.OWNER),
                () -> service.write(MISSING, 0, change, ProblemDraft.Editor.OWNER));
        assertSameRefusal(() -> service.save(alicesDraft.id(), alicesDraft.version(), ProblemDraftService.Kind.TEXT),
                () -> service.save(MISSING, 0, ProblemDraftService.Kind.TEXT));
        assertSameRefusal(() -> service.delete(alicesDraft.id(), alicesDraft.version()),
                () -> service.delete(MISSING, 0));

        assertThat(repository.find(alice.id(), ConversationScope.all(), alicesDraft.id())).contains(alicesDraft);
    }

    @Test
    void bobsDraftCannotTakeALineFromAlicesAssemblyDraft() {
        LoggedIn.inConversation(bob, conversations.of(bob));

        assertThatThrownBy(() -> service.create(new ProblemDraftContent(null, "Условие Б", "", whole(alicesPhoto),
                null, null, null, null, null, null), ProblemDraft.Editor.ASSISTANT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(service.drafts()).isEmpty();
    }

    /** ADR-0070: Помощник в другом Разговоре того же учителя не видит черновика — отказ как на несуществующий. */
    @Test
    void aliceInAnotherConversationDoesNotSeeHerDraft() {
        LoggedIn.inConversation(alice, conversations.of(alice));
        ProblemDraftChange change = new ProblemDraftChange(null, "Условие Б", null, null, null, null, null, null,
                null, null);

        assertThat(service.drafts()).isEmpty();
        assertSameRefusal(() -> service.draft(alicesDraft.id()), () -> service.draft(MISSING));
        assertSameRefusal(() -> service.write(alicesDraft.id(), alicesDraft.version(), change,
                        ProblemDraft.Editor.ASSISTANT),
                () -> service.write(MISSING, 0, change, ProblemDraft.Editor.ASSISTANT));
        assertSameRefusal(() -> service.delete(alicesDraft.id(), alicesDraft.version()),
                () -> service.delete(MISSING, 0));
        assertThat(repository.find(alice.id(), ConversationScope.all(), alicesDraft.id())).contains(alicesDraft);
    }

    /** Спека problem-intake, «Строка по файлу другого Разговора». */
    @Test
    void lineOnAFileOfAnotherConversationIsRefusedAsAMissingOne() {
        LoggedIn.inConversation(alice, conversations.of(alice));
        ProblemDraftContent onOtherFile = new ProblemDraftContent(null, "Условие", "", whole(alicesPhoto),
                null, null, null, null, null, null);
        ProblemDraftContent onMissingFile = new ProblemDraftContent(null, "Условие", "", new PdfAssemblyOrder(
                List.of(new PdfAssemblyOrder.Line(new AssemblyDraftId(Long.MAX_VALUE), 1, 1))),
                null, null, null, null, null, null);

        String missing = refusal(() -> service.create(onMissingFile, ProblemDraft.Editor.ASSISTANT));
        assertThat(refusal(() -> service.create(onOtherFile, ProblemDraft.Editor.ASSISTANT))).isEqualTo(missing);
        assertThat(service.drafts()).isEmpty();
    }

    /** Страница видит черновики всех Разговоров своего учителя. */
    @Test
    void pageSeesDraftsOfEveryConversation() {
        LoggedIn.as(alice);

        assertThat(service.drafts()).extracting(ProblemDraft::id).containsExactly(alicesDraft.id());
        assertThat(service.draft(alicesDraft.id())).isEqualTo(alicesDraft);
    }

    /** Заводит черновик только Помощник в Разговоре. */
    @Test
    void pageCannotCreateADraft() {
        LoggedIn.as(alice);

        assertThatThrownBy(() -> service.create(new ProblemDraftContent(null, "Условие", "", null,
                null, null, null, null, null, null), ProblemDraft.Editor.OWNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Разговор");
    }

    private AssemblyDraft photo(AssistantConversationId talk) throws IOException {
        return assemblyDrafts.attach(talk, List.of(new AssemblyDraftService.Source("лист.png",
                new ByteArrayInputStream(AssemblyDraftServiceTest.png())))).getFirst();
    }

    private static String refusal(Runnable call) {
        try {
            call.run();
        } catch (IllegalArgumentException refused) {
            return refused.getMessage();
        }
        throw new AssertionError("вызов не отклонён");
    }

    private static PdfAssemblyOrder whole(AssemblyDraft photo) {
        return new PdfAssemblyOrder(List.of(new PdfAssemblyOrder.Line(photo.id(), 1, 1)));
    }

    /** Чужой и несуществующий отклоняются одним видом отказа с тем же текстом, кроме номера. */
    private static void assertSameRefusal(Runnable foreign, Runnable missing) {
        assertThatThrownBy(foreign::run).isInstanceOf(ProblemDraftNotFoundException.class)
                .hasMessageStartingWith("Черновика Задачи с идентификатором");
        assertThatThrownBy(missing::run).isInstanceOf(ProblemDraftNotFoundException.class)
                .hasMessageStartingWith("Черновика Задачи с идентификатором");
    }
}
