package ru.locus.student;

import org.springframework.web.util.UriComponentsBuilder;

/**
 * Отбор списка Учеников так, как он пришёл в адресе: {@code withdrawn=true} —
 * выбывшие, иначе действующие (ADR-0040). Им пользуются все обработчики,
 * рисующие левую панель Учеников, — список, карточка и экран Владения
 * (design.md tablet-student-mastery, Р1): после выбора Ученика и после
 * действия слева остаётся тот же список.
 *
 * <p>Это разбор запроса, а не условие сервиса: Учеников своего Учителя
 * отбирает {@link StudentService}. Ссылки списка, «К списку», «Следующий
 * Ученик» и действия карточки несут отбор {@link #link(String)}.
 */
public record StudentQuery(Boolean withdrawn) {

    /** Нет параметра — действующие: связывание запроса отдаёт {@code null}. */
    public StudentQuery {
        withdrawn = Boolean.TRUE.equals(withdrawn);
    }

    /** Отбор по умолчанию — действующие. */
    public static StudentQuery none() {
        return new StudentQuery(false);
    }

    /** Адрес {@code path} с этим отбором в запросе; у действующих — {@code path} как есть. */
    public String link(String path) {
        if (!withdrawn) {
            return path;
        }
        int anchor = path.indexOf('#');
        String bare = anchor < 0 ? path : path.substring(0, anchor);
        String tail = anchor < 0 ? "" : path.substring(anchor);
        return UriComponentsBuilder.fromUriString(bare).queryParam("withdrawn", true).build().toUriString() + tail;
    }
}
