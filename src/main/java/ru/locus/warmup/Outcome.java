package ru.locus.warmup;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import ru.locus.problem.ProblemId;

/**
 * Одна клетка итогов участника с формы Разминки: Задача и выбранное
 * значение.
 *
 * <p>{@code value == null} — пустая клетка: Ученик эту Задачу не писал
 * или до неё не дошли. Пустая клетка не хранится — сервис удаляет строку
 * итога, а не пишет «пусто» (ADR-0061); «не справился» — это
 * {@link WarmupOutcome#FAILED}, суждение, и путать их нельзя. Устроено
 * по образцу {@link ru.locus.mastery.Mark}.
 *
 * @param value итог; {@code null} — пустая клетка
 */
public record Outcome(ProblemId problem, WarmupOutcome value) {

    public Outcome {
        if (problem == null) {
            throw new IllegalArgumentException("У итога Разминки должна быть Задача");
        }
    }

    /**
     * Итоги из формы участника: список {@code problem}, по элементу
     * на Задачу состава, и итог Задачи с номером {@code i} — радиогруппа
     * {@code outcome-<i>} (design.md tablet-works-warmup, Р4), как значения
     * ячеек у {@link ru.locus.mastery.Mark#fromForm}. Пустое или
     * отсутствующее значение — пустая клетка. Список контроллер читает
     * сырым из запроса по той же причине, что там.
     *
     * @param problems  значения {@code problem}; {@code null} — полей нет
     * @param outcomeAt значение {@code outcome-<i>} по номеру Задачи;
     *                  {@code null} — поле не пришло
     * @throws IllegalArgumentException неизвестное значение отвергает
     *         {@link WarmupOutcome#valueOf}
     */
    public static List<Outcome> fromForm(String[] problems, IntFunction<String> outcomeAt) {
        String[] p = problems == null ? new String[0] : problems;
        List<Outcome> outcomes = new ArrayList<>();
        for (int i = 0; i < p.length; i++) {
            String raw = outcomeAt.apply(i);
            WarmupOutcome value = raw == null || raw.isBlank() ? null : WarmupOutcome.valueOf(raw);
            outcomes.add(new Outcome(new ProblemId(Long.parseLong(p[i])), value));
        }
        return List.copyOf(outcomes);
    }
}
