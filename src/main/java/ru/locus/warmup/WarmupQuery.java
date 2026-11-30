package ru.locus.warmup;

import org.springframework.web.util.UriComponentsBuilder;
import ru.locus.student.StudentId;

/**
 * Отбор списка Разминок так, как он пришёл в адресе: параметр
 * {@code student} — Разминки, где Ученик участник (с его карточки).
 * Им пользуются оба обработчика, рисующие список, — {@code /warmups}
 * и страница Разминки (design.md tablet-works-warmup, Р3): левая панель
 * страницы Разминки — тот же список с тем же отбором.
 *
 * <p>Это разбор запроса, а не условие сервиса: чужого Ученика отклоняет
 * {@link WarmupService#list}. Ссылки списка, «К списку» и действия
 * карточки несут отбор {@link #link(String)}, чтобы после перехода
 * и после действия слева остался тот же список.
 */
public record WarmupQuery(Long student) {

    /** Ученик отбора или {@code null} — все Разминки. */
    public StudentId studentId() {
        return student == null ? null : new StudentId(student);
    }

    /** Адрес {@code path} с этим отбором в запросе; без отбора — {@code path} как есть. */
    public String link(String path) {
        if (student == null) {
            return path;
        }
        int anchor = path.indexOf('#');
        String bare = anchor < 0 ? path : path.substring(0, anchor);
        String tail = anchor < 0 ? "" : path.substring(anchor);
        return UriComponentsBuilder.fromUriString(bare).queryParam("student", student).build().toUriString() + tail;
    }
}
