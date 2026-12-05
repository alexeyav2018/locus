package ru.locus.assistant;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Разговор вызова — единственный компонент, знающий, в каком Разговоре
 * действует Помощник (ADR-0070; design.md conversation-owns-drafts, Р1).
 *
 * <p>Разговор приходит так же, как владелец у {@code CurrentUser}: из личности
 * вызова, а не из запроса. Токен Реплики выпущен на пару «Пользователь ×
 * Разговор», и {@link TurnTokenFilter} кладёт Разговор в подробности входа.
 * Поэтому Разговор нельзя ни подставить аргументом инструмента, ни забыть:
 * сервис, ограничивающий им вызов, берёт его отсюда.
 *
 * <p>Пусто — вызов со страницы: вошедший формой действует во всех своих
 * Разговорах.
 */
@Component
public class CurrentConversation {

    /** Разговор Реплики, от имени которой идёт вызов; пусто — вызов со страницы. */
    public Optional<AssistantConversationId> id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getDetails() instanceof AssistantConversationId conversation) {
            return Optional.of(conversation);
        }
        return Optional.empty();
    }
}
