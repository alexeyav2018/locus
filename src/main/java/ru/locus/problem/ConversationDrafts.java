package ru.locus.problem;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import ru.locus.Addresses;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.assistant.ConversationContent;
import ru.locus.assistant.ConversationFile;
import ru.locus.assistant.ConversationFiles;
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
 *
 * <p>Он же отвечает на {@link ConversationFiles} — список файлов Разговора
 * для панели файлов на странице Помощника (design.md assistant-three-panes, Р7).
 */
@Component
public class ConversationDrafts implements ConversationContent, ConversationFiles {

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
    public Map<AssistantConversationId, Held> held(UserId owner, Collection<AssistantConversationId> conversations) {
        Map<AssistantConversationId, Integer> drafts = problemDrafts.countByConversation(owner, conversations);
        Map<AssistantConversationId, Integer> files = assemblyDrafts.countByConversation(owner, conversations);
        Map<AssistantConversationId, Held> held = new HashMap<>();
        drafts.forEach((id, count) -> held.merge(id, new Held(count, 0), Held::plus));
        files.forEach((id, count) -> held.merge(id, new Held(0, count), Held::plus));
        return held;
    }

    @Override
    public List<ConversationFile> files(UserId owner, AssistantConversationId conversation) {
        return assemblyDrafts.findByOwner(owner, ConversationScope.of(conversation)).stream()
                .filter(file -> file.number().isPresent())
                .sorted(Comparator.comparing(file -> file.number().orElseThrow()))
                .map(file -> new ConversationFile(file.number().orElseThrow(), file.originalName(), file.pageCount(),
                        Addresses.PROBLEMS + "/drafts/" + file.id().value() + "/pages/1"))
                .toList();
    }

    @Override
    public void remove(UserId owner, AssistantConversationId conversation) {
        problemDrafts.deleteInConversation(owner, conversation);
        assemblyDraftService.removeAfterCommit(assemblyDrafts.deleteInConversation(owner, conversation));
    }
}
