package ru.locus.assistant;

import java.util.List;
import ru.locus.user.UserId;

/**
 * Вопрос страницы Помощника к области, хранящей файлы Разговора: «какие
 * файлы приложены к этому Разговору» — панель файлов у Администратора
 * (design.md assistant-three-panes, Р7).
 *
 * <p>Направление зависимости — от области к {@code ru.locus.assistant},
 * как у {@link ConversationContent}; ответчик — {@code ConversationDrafts}
 * в области Задач.
 */
public interface ConversationFiles {

    /**
     * Файлы Разговора владельца по сквозному номеру; у чужого
     * и несуществующего Разговора — пусто.
     */
    List<ConversationFile> files(UserId owner, AssistantConversationId conversation);
}
