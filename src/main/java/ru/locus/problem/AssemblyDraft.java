package ru.locus.problem;

import java.time.Instant;
import java.util.Optional;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.user.UserId;

/**
 * Черновик сборки — исходник, загруженный Администратором, чтобы собрать
 * из него PDF слота Задачи: картинка или сборник PDF (ADR-0044).
 *
 * Личный: принадлежит загрузившему и сущностью предметной области
 * не является — Задача о нём ничего не помнит, в хранилище ложится только
 * собранный результат. Бывает двух видов (ADR-0070): <b>черновик формы</b>
 * Задачи — временный, живёт до сборки; <b>файл Разговора</b> — приложен
 * к Реплике Помощника и живёт, пока жив Разговор.
 *
 * @param conversation Разговор файла; пусто — черновик формы Задачи
 * @param number номер файла в Разговоре — «Файл N», сквозной, от единицы,
 *               не меняется и не переиспользуется (design.md
 *               conversation-files, Р1); у черновика формы пусто
 * @param fileName имя файла в рабочей папке черновиков; наружу не уходит
 * @param pageCount у картинки — единица: она становится одной страницей
 */
public record AssemblyDraft(AssemblyDraftId id,
                            UserId owner,
                            Optional<AssistantConversationId> conversation,
                            Optional<Integer> number,
                            String originalName,
                            Kind kind,
                            String contentType,
                            int pageCount,
                            String fileName,
                            Instant createdAt) {

    /** Вид исходника: от него зависит, чем станет строка сборки. */
    public enum Kind {
        /** Картинка JPEG или PNG — ровно одна страница результата. */
        IMAGE,
        /** PDF — из него берётся диапазон целых страниц. */
        PDF
    }
}
