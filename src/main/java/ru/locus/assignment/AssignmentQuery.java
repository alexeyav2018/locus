package ru.locus.assignment;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.util.UriComponentsBuilder;
import ru.locus.student.StudentId;

/**
 * Отбор сводки Заданий так, как он пришёл в адресе: параметры
 * {@code student}, {@code batch}, {@code dueFrom}, {@code dueTo}
 * и {@code notSubmitted}. Им пользуются оба обработчика, рисующие
 * список, — сводка и страница Задания (design.md tablet-shell, Р4):
 * левая панель страницы Задания — та же сводка с тем же отбором.
 *
 * <p>Период срока назван {@code dueFrom} и {@code dueTo}: {@code from} —
 * возврат (ADR-0042, ADR-0060).
 *
 * <p>Это разбор запроса, а не условие сервиса: правило «начало периода
 * не позже конца» живёт в {@link AssignmentFilter}, и {@link #filter()}
 * отказывает его отказом. Ссылки списка и формы карточки несут отбор
 * {@link #link(String)}, чтобы после перехода и после действия слева
 * остался тот же список.
 */
public record AssignmentQuery(Long student,
                              Long batch,
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueFrom,
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueTo,
                              Boolean notSubmitted) {

    /** Без отбора — вся сводка. */
    public static AssignmentQuery none() {
        return new AssignmentQuery(null, null, null, null, null);
    }

    /** Условия сервиса; перепутанный период — {@link IllegalArgumentException}. */
    public AssignmentFilter filter() {
        return new AssignmentFilter(
                student == null ? null : new StudentId(student),
                batch == null ? null : new AssignmentBatchId(batch),
                dueFrom, dueTo, Boolean.TRUE.equals(notSubmitted));
    }

    /** Адрес {@code path} с этим отбором в запросе; без отбора — {@code path} как есть. */
    public String link(String path) {
        UriComponentsBuilder address = UriComponentsBuilder.fromPath(path);
        if (student != null) {
            address.queryParam("student", student);
        }
        if (batch != null) {
            address.queryParam("batch", batch);
        }
        if (dueFrom != null) {
            address.queryParam("dueFrom", dueFrom);
        }
        if (dueTo != null) {
            address.queryParam("dueTo", dueTo);
        }
        if (Boolean.TRUE.equals(notSubmitted)) {
            address.queryParam("notSubmitted", true);
        }
        return address.build().toUriString();
    }
}
