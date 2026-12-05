package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import ru.locus.IntegrationTest;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.file.FileType;
import ru.locus.user.Role;
import ru.locus.user.UserId;

/**
 * Черновик Задачи принадлежит загрузившему и его Разговору (ADR-0070):
 * репозиторий знает, чей черновик, — и не может не знать.
 *
 * По образцу {@link OwnerIsRequiredByDraftsTest}: у каждого публичного
 * метода {@link ProblemDraftRepository} среди параметров есть
 * {@link UserId}. Исключений нет: срока и уборки при старте у Черновика
 * Задачи больше нет — он уходит сохранением, удалением или с Разговором.
 *
 * Второй рубеж — база: строка сборки ссылается на Черновик сборки, а черновик
 * на Разговор составным ключом с владельцем, и чужого она не примет, даже
 * если сервис проверку пропустит; без Разговора черновика не бывает.
 */
class OwnerIsRequiredByProblemDraftsTest extends IntegrationTest {

    private static final Class<?> REPOSITORY = ProblemDraftRepository.class;

    @Autowired
    private JdbcClient database;

    @Autowired
    private ProblemDraftRepository drafts;

    @Autowired
    private AssemblyDraftRepository assemblyDrafts;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    @AfterEach
    void removeDrafts() {
        testDrafts.clearProblemDrafts();
    }

    @Test
    void everyPublicMethodTakesTheOwner() {
        List<Method> exposed = Arrays.stream(REPOSITORY.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> !method.isSynthetic())
                .toList();
        assertThat(exposed).isNotEmpty();
        for (Method method : exposed) {
            String name = REPOSITORY.getSimpleName() + "." + method.getName();
            assertThat(method.getParameterTypes())
                    .as("метод %s обязан принимать владельца (ADR-0027)", name)
                    .contains(UserId.class);
        }
    }

    @Test
    void draftTablesHaveTheOwnerColumn() {
        for (String table : List.of("problem_draft", "problem_draft_line")) {
            List<String> columns = database.sql("""
                            select column_name
                            from information_schema.columns
                            where table_name = ?
                            """)
                    .param(table)
                    .query(String.class)
                    .list();

            assertThat(columns).as("%s без колонки «чей» увидят все", table).contains("user_id");
        }
    }

    @Test
    void databaseRefusesALineOnAnotherOwnersAssemblyDraft() {
        TestAccounts.Account bobAccount = accounts.settled(Role.ADMINISTRATOR);
        UserId alice = accounts.settled(Role.ADMINISTRATOR).id();
        UserId bob = bobAccount.id();
        AssemblyDraftId alicesPhoto = assemblyDrafts.create(alice, null, "лист.jpg", AssemblyDraft.Kind.IMAGE,
                FileType.JPEG, 1, UUID.randomUUID().toString(), Instant.now());
        ProblemDraftContent onAlicesPhoto = new ProblemDraftContent(null, "", "", new PdfAssemblyOrder(List.of(
                new PdfAssemblyOrder.Line(alicesPhoto, 1, 1))), null, null, null, null, null, null);
        AssistantConversationId bobsTalk = conversations.of(bobAccount);

        assertThatThrownBy(() -> drafts.create(bob, bobsTalk, null, onAlicesPhoto, ProblemDraft.Editor.ASSISTANT,
                Instant.now()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRefusesADraftInAnotherOwnersConversation() {
        TestAccounts.Account aliceAccount = accounts.settled(Role.ADMINISTRATOR);
        UserId bob = accounts.settled(Role.ADMINISTRATOR).id();
        AssistantConversationId alicesTalk = conversations.of(aliceAccount);
        ProblemDraftContent empty = new ProblemDraftContent(null, "", "", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> drafts.create(bob, alicesTalk, null, empty, ProblemDraft.Editor.ASSISTANT,
                Instant.now()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void problemDraftCannotLiveOutsideAConversation() {
        String nullable = database.sql("""
                        select is_nullable
                        from information_schema.columns
                        where table_name = 'problem_draft' and column_name = 'conversation_id'
                        """)
                .query(String.class)
                .single();

        assertThat(nullable).isEqualTo("NO");
    }
}
