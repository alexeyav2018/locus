package ru.locus.assistant;

/**
 * Разговор в панели Разговоров (design.md assistant-three-panes, Р5):
 * сводка и сколько в нём черновиков Задачи ждёт вычитки.
 *
 * @param drafts черновики Задачи, заведённые в Разговоре; ноль — нет ни одного
 */
public record ListedConversation(ConversationSummary summary, int drafts) {
}
