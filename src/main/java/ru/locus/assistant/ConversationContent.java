package ru.locus.assistant;

import ru.locus.user.UserId;

/**
 * Вопрос, который Помощник задаёт областям, хранящим данные Разговора:
 * «что у тебя пропадёт с этим Разговором» и «убери своё» (ADR-0070;
 * design.md conversation-owns-drafts, Р4).
 *
 * <p>Ответчик сейчас один — {@code ConversationDrafts} в области Задач:
 * Черновики Задачи и файлы Разговора. Ключи с данных ответчиков
 * на Разговор — без каскада: забытый ответчик даёт отказ базы при удалении,
 * а не тихо брошенный файл на диске.
 *
 * <p>Направление зависимости — от области к {@code ru.locus.assistant},
 * как у {@link TurnAttachments}; образец — {@code NodeContent}
 * и {@code StudentUsage}.
 */
public interface ConversationContent {

    /**
     * Что пропадёт с Разговором владельца; у чужого и несуществующего —
     * {@link Held#NONE}.
     */
    Held held(UserId owner, AssistantConversationId conversation);

    /**
     * Убирает своё из Разговора владельца в транзакции вызывающего; то, что
     * лежит вне базы, — после её фиксации. Чужой Разговор не трогает.
     */
    void remove(UserId owner, AssistantConversationId conversation);

    /**
     * Несохранённое Разговора — для подтверждения удаления.
     *
     * @param drafts Черновики Задачи
     * @param files  файлы, приложенные к Репликам
     */
    record Held(int drafts, int files) {

        /** Ничего не пропадёт. */
        public static final Held NONE = new Held(0, 0);

        /** Сумма ответов двух областей. */
        public Held plus(Held other) {
            return new Held(drafts + other.drafts, files + other.files);
        }

        /** Пропадёт ли хоть что-то. */
        public boolean empty() {
            return drafts == 0 && files == 0;
        }
    }
}
