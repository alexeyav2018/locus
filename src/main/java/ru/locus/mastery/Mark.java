package ru.locus.mastery;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.taxonomy.TaxonomyNodeId;

/**
 * Одна простановка с формы ячеек: ячейка и новое значение.
 *
 * <p>Форма шлёт по строке на каждую ячейку Задачи, и у большинства
 * из них выбрано «без изменения» — это {@code status == null}, и такую
 * строку сервис пропускает. {@code null} здесь — не «неизвестно»:
 * «неизвестно» — это {@link MasteryStatus#UNKNOWN}, и его простановка
 * <b>снимает</b> отметку (ADR-0039). Различие важно: перепутав их, форма
 * стирала бы все отметки Задачи при каждом сохранении.
 *
 * @param status новое значение; {@code null} — ячейку не трогать
 */
public record Mark(TaxonomyNodeId topic, SolutionMethodId method, MasteryStatus status) {

    public Mark {
        if (topic == null) {
            throw new IllegalArgumentException("У отметки должна быть Тема");
        }
        if (method == null) {
            throw new IllegalArgumentException("У отметки должен быть Метод");
        }
    }

    /**
     * Отметки из формы ячеек: два параллельных списка {@code topic}
     * и {@code method}, по элементу на ячейку, и значение ячейки
     * с номером {@code i} — радиогруппа {@code status-<i>}
     * (design.md tablet-works-warmup, Р4): у радиогруппы имя одно
     * на группу, поэтому значения ячеек одним повторяющимся именем идти
     * не могут. Пустое или отсутствующее значение — «без изменения».
     * Списки контроллер читает сырыми из запроса, а не через
     * {@code @RequestParam List<String>}: конвертер Spring разбирает
     * единственное значение как список через запятую и пустую строку
     * превращает в пустой список — списки разошлись бы по длине,
     * и форма ломалась бы молча.
     *
     * @param topics   значения {@code topic}; {@code null} — полей нет
     * @param methods  значения {@code method}; {@code null} — полей нет
     * @param statusAt значение {@code status-<i>} по номеру ячейки;
     *                 {@code null} — поле не пришло
     * @throws IllegalArgumentException разошедшиеся длины — испорченная
     *         форма; неизвестное значение шкалы отвергает
     *         {@link MasteryStatus#valueOf}
     */
    public static List<Mark> fromForm(String[] topics, String[] methods, IntFunction<String> statusAt) {
        String[] t = topics == null ? new String[0] : topics;
        String[] m = methods == null ? new String[0] : methods;
        if (t.length != m.length) {
            throw new IllegalArgumentException("Форма ячеек повреждена: Темы и Методы не сходятся по числу");
        }
        List<Mark> marks = new ArrayList<>();
        for (int i = 0; i < t.length; i++) {
            String value = statusAt.apply(i);
            MasteryStatus status = value == null || value.isBlank() ? null : MasteryStatus.valueOf(value);
            marks.add(new Mark(new TaxonomyNodeId(Long.parseLong(t[i])),
                               new SolutionMethodId(Long.parseLong(m[i])),
                               status));
        }
        return List.copyOf(marks);
    }

    /** Ключ ячейки, к которой относится простановка. */
    public Cell cell() {
        return new Cell(topic, method);
    }
}
