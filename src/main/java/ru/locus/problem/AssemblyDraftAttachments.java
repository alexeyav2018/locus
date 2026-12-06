package ru.locus.problem;

import java.util.List;
import org.springframework.stereotype.Component;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.assistant.TurnAttachment;
import ru.locus.assistant.TurnAttachments;

/**
 * Ответ области Задач на вопрос {@link TurnAttachments}: файлы из реплики
 * становятся файлами Разговора — Черновиками сборки вошедшего, которые
 * живут, пока жив Разговор (ADR-0070), — тем же приёмом
 * {@link AssemblyDraftService#attach}, что у формы Задачи, с его правами
 * (Администратор), распознаванием вида и отказами (design.md
 * assistant-chat, Р5).
 *
 * <p>Файлы принимаются все или ни одного; отказ называет имя отклонённого
 * файла — номера у него нет (design.md assistant-multiple-files, Р3;
 * conversation-files, Р2). Помощник получает по каждому файлу его номер
 * в Разговоре — «Файл N», сквозной (conversation-files, Р1), — и номер
 * черновика: по нему он смотрит страницы и режет куски инструментами
 * черновиков ({@link AssemblyDraftTools}).
 */
@Component
public class AssemblyDraftAttachments implements TurnAttachments {

    private final AssemblyDraftService drafts;

    public AssemblyDraftAttachments(AssemblyDraftService drafts) {
        this.drafts = drafts;
    }

    @Override
    public List<String> attach(AssistantConversationId conversation, List<TurnAttachment> files) {
        List<AssemblyDraft> created;
        try {
            created = drafts.attach(conversation, files.stream()
                    .map(file -> new AssemblyDraftService.Source(file.name(), file.content()))
                    .toList());
        } catch (SourceRefusedException refusal) {
            // Отказ черновика сам называет файл «имя» — номера у отклонённого нет (Р2)
            throw new IllegalArgumentException(refusal.getMessage(), refusal.getCause());
        }
        return created.stream()
                .map(draft -> "Файл " + draft.number().orElseThrow() + ": загружен черновик сборки "
                        + draft.id().value() + " «" + draft.originalName() + "», страниц: " + draft.pageCount() + ".")
                .toList();
    }
}
