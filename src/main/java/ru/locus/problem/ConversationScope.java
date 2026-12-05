package ru.locus.problem;

import java.util.List;
import java.util.Optional;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.assistant.CurrentConversation;

/**
 * Область чтения и записи черновиков по Разговору (ADR-0070;
 * design.md conversation-owns-drafts, Р2).
 *
 * <p>{@link #all()} — все Разговоры владельца и черновики формы Задачи:
 * так видит свои черновики страница. {@link #of} — один Разговор: так
 * видит их Помощник, действующий в Разговоре своей Реплики. Владелец
 * в область не входит — он по-прежнему отдельным {@code UserId} в каждом
 * методе репозитория (ADR-0027).
 *
 * <p>Область вызова даёт {@link #current}: Разговор берётся из личности
 * ({@link CurrentConversation}), а не из запроса, — подставить чужой нельзя.
 */
public record ConversationScope(Optional<AssistantConversationId> conversation) {

    /** Все Разговоры владельца и черновики формы — вызов со страницы. */
    public static ConversationScope all() {
        return new ConversationScope(Optional.empty());
    }

    /** Только один Разговор. */
    public static ConversationScope of(AssistantConversationId conversation) {
        return new ConversationScope(Optional.of(conversation));
    }

    /** Область вызова: Разговор Реплики у Помощника, все — у страницы. */
    public static ConversationScope current(CurrentConversation currentConversation) {
        return new ConversationScope(currentConversation.id());
    }

    /**
     * Условие SQL на колонку Разговора — пусто у {@link #all()}; параметр
     * к нему добавляет {@link #bind}.
     */
    String condition(String column) {
        return conversation.isPresent() ? " and " + column + " = ?" : "";
    }

    /** Добавляет параметр условия {@link #condition}, если оно есть. */
    void bind(List<Object> params) {
        conversation.ifPresent(id -> params.add(id.value()));
    }
}
