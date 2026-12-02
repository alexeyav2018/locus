package ru.locus.theory;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Теоретического материала с таким номером нет.
 *
 * Непойманное отвечает 404 своей страницей «не найдено». Наследник
 * {@link IllegalArgumentException} намеренно: формы действий ловят её
 * как отказ с текстом, и это поведение остаётся прежним (design.md
 * library-not-found-404, Р1).
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class TheoryMaterialNotFoundException extends IllegalArgumentException {

    public TheoryMaterialNotFoundException(TheoryMaterialId id) {
        super("Теоретического материала № " + id.value() + " не существует");
    }
}
