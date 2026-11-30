package ru.locus.student;

import java.util.List;
import java.util.Optional;

/**
 * Левая панель Учеников на каркасе рабочего места: список своего Учителя
 * с отбором, как он показан (design.md tablet-student-mastery, Р1).
 *
 * <p>Строит её {@link #of}: действующие либо выбывшие — по отбору, оба
 * списка уже отфильтрованы по владельцу сервисом. «Следующий Ученик» —
 * порядок показа, а не правило предметной области: его и считает
 * {@link #next}.
 *
 * @param students Ученики в порядке показа
 * @param query    отбор, который несут ссылки панели
 */
public record StudentPane(List<Student> students, StudentQuery query) {

    public StudentPane {
        students = List.copyOf(students);
    }

    /** Панель своего Учителя по отбору. */
    public static StudentPane of(StudentService service, StudentQuery query) {
        return new StudentPane(query.withdrawn() ? service.withdrawn() : service.active(), query);
    }

    /**
     * Следующий за Учеником в списке; пусто у последнего и у Ученика,
     * которого в списке нет (выбывший, открытый при списке действующих).
     */
    public Optional<Student> next(StudentId id) {
        for (int i = 0; i < students.size() - 1; i++) {
            if (students.get(i).id().equals(id)) {
                return Optional.of(students.get(i + 1));
            }
        }
        return Optional.empty();
    }

    /** Тот же {@link #next}, но для шаблона: следующий либо {@code null}. */
    public Student nextOrNull(StudentId id) {
        return next(id).orElse(null);
    }
}
