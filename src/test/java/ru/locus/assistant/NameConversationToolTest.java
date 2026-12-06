package ru.locus.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.user.Role;

/**
 * Спека {@code assistant-tools}, «Помощник называет свой Разговор»
 * (design.md assistant-three-panes, Р3, Р4): название пишется Разговору
 * из личности вызова, один раз, обрезанным и не длиннее предела; чужой
 * Разговор не называется.
 */
class NameConversationToolTest extends IntegrationTest {

    @Autowired
    private TestConversations conversations;
    @Autowired
    private TestAccounts accounts;
    @Autowired
    private ToolRegistry registry;
    @Autowired
    private tools.jackson.databind.json.JsonMapper jsonMapper;
    @Autowired
    private AssistantRepository repository;
    @Autowired
    private AssistantService service;

    private ToolCalls tools;
    private TestAccounts.Account teacher;

    @BeforeEach
    void teacherWithTools() {
        tools = new ToolCalls(registry, jsonMapper, conversations);
        teacher = accounts.settled(Role.TEACHER);
    }

    @AfterEach
    void nobody() {
        LoggedIn.nobody();
    }

    /** Сценарий «Первое название»: Разговор Реплики назван, лишние пробелы сняты. */
    @Test
    void firstCallNamesTheConversationOfTheTurn() {
        AssistantConversationId conversation = conversations.withTurn(teacher, "разбери лист");

        var answer = tools.json(tools.call(teacher, conversation, "name_conversation",
                Map.of("title", "  Лист   по логарифмам ")));

        assertThat(answer.get("title").asString()).isEqualTo("Лист по логарифмам");
        assertThat(repository.conversationTitle(teacher.id(), conversation)).contains("Лист по логарифмам");
        assertThat(repository.conversationsOf(teacher.id(), 30))
                .filteredOn(summary -> summary.id().equals(conversation))
                .extracting(ConversationSummary::label)
                .containsExactly("Лист по логарифмам");
    }

    /** Сценарий «Повторное название»: отказ называет нынешнее, название прежнее. */
    @Test
    void namedConversationIsNotRenamed() {
        AssistantConversationId conversation = conversations.withTurn(teacher, "разбери лист");
        tools.json(tools.call(teacher, conversation, "name_conversation", Map.of("title", "Лист по логарифмам")));

        String refusal = ToolCalls.refusal(tools.call(teacher, conversation, "name_conversation",
                Map.of("title", "Другое")));

        assertThat(refusal).contains("уже есть название").contains("Лист по логарифмам");
        assertThat(repository.conversationTitle(teacher.id(), conversation)).contains("Лист по логарифмам");
    }

    /** Сценарий «Пустое и длинное название». */
    @Test
    void blankAndTooLongTitlesAreRefused() {
        AssistantConversationId conversation = conversations.withTurn(teacher, "разбери лист");

        assertThat(ToolCalls.refusal(tools.call(teacher, conversation, "name_conversation",
                Map.of("title", "   ")))).contains("title");
        assertThat(ToolCalls.refusal(tools.call(teacher, conversation, "name_conversation",
                Map.of("title", "я".repeat(AssistantService.TITLE_LIMIT + 1))))).contains("длиннее");
        assertThat(repository.conversationTitle(teacher.id(), conversation)).isEmpty();
    }

    /** Ровно предел знаков — годится: считаются знаки, а не байты. */
    @Test
    void titleOfExactlyTheLimitIsAccepted() {
        AssistantConversationId conversation = conversations.withTurn(teacher, "разбери лист");
        String title = "я".repeat(AssistantService.TITLE_LIMIT);

        tools.json(tools.call(teacher, conversation, "name_conversation", Map.of("title", title)));

        assertThat(repository.conversationTitle(teacher.id(), conversation)).contains(title);
    }

    /**
     * Сценарий «Только свой Разговор»: личность вызова учителя А с чужим
     * Разговором не называет Разговор учителя Б — запись идёт с владельцем.
     */
    @Test
    void foreignConversationIsNotNamed() {
        TestAccounts.Account other = accounts.settled(Role.TEACHER);
        AssistantConversationId foreign = conversations.withTurn(other, "чужой разговор");

        ToolCalls.refusal(tools.call(teacher, foreign, "name_conversation", Map.of("title", "Чужое")));

        assertThat(repository.conversationTitle(other.id(), foreign)).isEmpty();
    }

    /** Вызов не из Реплики — со страницы, без Разговора — отказ. */
    @Test
    void callWithoutATurnIsRefused() {
        LoggedIn.as(teacher);

        assertThatThrownBy(() -> service.nameConversation("Лист"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Помощник");
    }
}
