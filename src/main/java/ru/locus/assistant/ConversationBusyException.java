package ru.locus.assistant;

/**
 * Отказ удалить Разговор, пока в нём идёт Реплика (спека {@code assistant-chat},
 * «Учитель удаляет Разговор»): процесс Помощника ещё пишет в его ход
 * и пользуется его черновиками.
 */
public class ConversationBusyException extends RuntimeException {

    public ConversationBusyException() {
        super("В разговоре ещё идёт реплика — дождитесь ответа или остановите её, затем удаляйте");
    }
}
