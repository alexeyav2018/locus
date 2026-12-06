package ru.locus.assistant;

import java.util.List;

/**
 * Вопрос, который Помощник задаёт области, умеющей принять файл: «прими
 * файл к Реплике и скажи, что передать Помощнику» (design.md
 * assistant-chat, Р5).
 *
 * <p>У процесса Помощника файлов нет (ADR-0057): файл учителя ложится
 * в Локус, а Помощник получает в запросе строку о том, где его найти
 * инструментами, — по строке на файл. Ответчик один — {@code AssemblyDraftAttachments}
 * в области Задач: файл становится файлом Разговора — Черновиком сборки вошедшего.
 *
 * <p>Направление зависимости — от области Задач к {@code ru.locus.assistant},
 * как у {@link Tools}: Помощник не знает областей ни одной, спрашивает
 * он, отвечает знающий. Образец — {@code NodeContent} и {@code StudentUsage}.
 */
public interface TurnAttachments {

    /**
     * Принимает файлы от имени вошедшего в Разговор {@code conversation} —
     * все или ни одного; права и отказы — того, кто принимает (design.md
     * assistant-multiple-files, Р3). Принятые живут, пока жив Разговор
     * (ADR-0070; design.md conversation-owns-drafts, Р3).
     *
     * @param conversation Разговор вошедшего, к Реплике которого приложены файлы
     * <p>Принятый файл получает номер, сквозной по Разговору, — «Файл N»
     * (design.md conversation-files, Р1, Р2); отклонённый номера не тратит.
     *
     * @param conversation Разговор вошедшего, к Реплике которого приложены файлы
     * @return по строке запроса на файл, в порядке списка: каждая скажет
     *         Помощнику, где файл, и начинается с «Файл N» — номера в Разговоре
     * @throws IllegalArgumentException файл не подходит — ни один не принят;
     *                                  текст называет {@link TurnAttachment#name()}
     *                                  отклонённого и причину
     */
    List<String> attach(AssistantConversationId conversation, List<TurnAttachment> files);
}
