package ru.locus.problem;

import org.springframework.stereotype.Component;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.assistant.ConversationContent;
import ru.locus.user.UserId;

/**
 * Ответ области Задач на вопрос {@link ConversationContent}: Черновики
 * Задачи и файлы Разговора живут, пока жив Разговор, и уходят вместе с ним
 * (ADR-0070; design.md conversation-owns-drafts, Р4).
 *
 * <p>Сначала удаляются Черновики Задачи — их строки сборки ссылаются
 * на файлы Разговора, — затем файлы Разговора; сами файлы с диска сносятся
 * после фиксации транзакции вызывающего, откат оставляет всё как было.
 * Задачи, заведённые в Разговоре, не трогаются: у Задачи Разговора нет.
 *
 * <p>Владелец — параметр, а не вошедший: Разговоры по сроку убирает
 * уборка, у которой вошедшего нет (Р6). Права проверяет вызывающий —
 * {@code AssistantService}; репозитории держат владельца в каждом SQL.
 */
@Component
public class ConversationDrafts implements ConversationContent {

    private final ProblemDraftRepository problemDrafts;
    private final AssemblyDraftRepository assemblyDrafts;
    private final AssemblyDraftService assemblyDraftService;

    public ConversationDrafts(ProblemDraftRepository problemDrafts, AssemblyDraftRepository assemblyDrafts,
            AssemblyDraftService assemblyDraftService) {
        this.problemDrafts = problemDrafts;
        this.assemblyDrafts = assemblyDrafts;
        this.assemblyDraftService = assemblyDraftService;
    }

    @Override
    public Held held(UserId owner, AssistantConversationId conversation) {
        return new Held(problemDrafts.countInConversation(owner, conversation),
                assemblyDrafts.countInConversation(owner, conversation));
    }

    @Override
    public void remove(UserId owner, AssistantConversationId conversation) {
        problemDrafts.deleteInConversation(owner, conversation);
        assemblyDraftService.removeAfterCommit(assemblyDrafts.deleteInConversation(owner, conversation));
    }
}
