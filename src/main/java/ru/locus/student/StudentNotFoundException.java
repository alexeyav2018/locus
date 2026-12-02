package ru.locus.student;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Ученика с таким идентификатором у вошедшего Учителя нет.
 *
 * Чужой Ученик и несуществующий для сервиса неразличимы: репозиторий
 * отвечает пусто в обоих случаях, потому что владелец стоит в самом запросе
 * (ADR-0027). Различие выдало бы существование чужой карточки, поэтому
 * и ответ наружу один — 404 (спека, «Прямой адрес чужого Ученика»).
 * Библиотечные области отвечают тем же 404 своими исключениями
 * ({@code ProblemNotFoundException}), но там это не тайна, а вежливость
 * к устаревшей ссылке.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class StudentNotFoundException extends RuntimeException {

    public StudentNotFoundException(StudentId id) {
        super("Ученика с идентификатором " + id.value() + " не существует");
    }
}
