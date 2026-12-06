package ru.locus.assistant;

import java.time.Instant;

/**
 * Разговор в списке Разговоров (design.md assistant-chat, Р10;
 * assistant-three-panes, Р3): когда в нём говорили последний раз, с чего
 * он начался и как его назвал Помощник.
 *
 * @param lastTurnAt  начало последней Реплики Разговора
 * @param firstPrompt запрос первой Реплики целиком; обрезает {@link #opening()}
 * @param title       название от Помощника; {@code null}, пока его нет
 */
public record ConversationSummary(AssistantConversationId id, Instant lastTurnAt, String firstPrompt, String title) {

    /** Сколько знаков первого запроса видно в списке. */
    static final int OPENING_LENGTH = 80;

    /** Как Разговор называется в списках: название от Помощника, а без него — начало первого запроса. */
    public String label() {
        return title == null ? opening() : title;
    }

    /** Начало первого запроса в одну строку, не длиннее {@link #OPENING_LENGTH} знаков. */
    public String opening() {
        String line = firstPrompt.strip().replaceAll("\\s+", " ");
        if (line.codePointCount(0, line.length()) <= OPENING_LENGTH) {
            return line;
        }
        return line.substring(0, line.offsetByCodePoints(0, OPENING_LENGTH)).strip() + "…";
    }
}
