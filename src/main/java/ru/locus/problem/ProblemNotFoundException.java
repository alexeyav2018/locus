package ru.locus.problem;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Задачи с таким номером в библиотеке нет.
 *
 * Непойманное отвечает 404 своей страницей «не найдено»: устаревшая ссылка
 * на Задачу — не поломка Локуса. Наследник {@link IllegalArgumentException}
 * намеренно: формы действий и инструменты Помощника ловят её как отказ
 * с текстом, и это поведение остаётся прежним (design.md
 * library-not-found-404, Р1). Библиотека общая — владельца здесь нет.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ProblemNotFoundException extends IllegalArgumentException {

    public ProblemNotFoundException(ProblemId id) {
        super("Задачи с номером " + id.value() + " не существует");
    }
}
