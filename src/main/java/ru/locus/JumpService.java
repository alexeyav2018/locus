package ru.locus;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import ru.locus.problem.NumberedProblems;
import ru.locus.problem.ProblemNumbers;
import ru.locus.problem.ProblemService;
import ru.locus.student.Group;
import ru.locus.student.GroupService;
import ru.locus.student.Student;
import ru.locus.student.StudentService;
import ru.locus.user.CurrentUser;
import ru.locus.user.Role;
import ru.locus.user.User;

/**
 * Отбор строки перехода (design.md command-palette, Р3, Р5): Ученики
 * и Группы по части имени, Задачи по номерам, действия по слову.
 *
 * Своих данных и своего репозитория нет: Ученики и Группы — только
 * из {@link StudentService#all()} и {@link GroupService#all()}, которые
 * сами подставляют владельца (ADR-0027), Задачи — прямым выбором общей
 * библиотеки без владельца (ADR-0064). Поэтому граница общего и личного
 * держится там же, где у всех экранов, и строка чужого не находит.
 *
 * Учеников и Групп у одного Учителя десятки — отбор в памяти дешевле
 * нового метода репозитория.
 */
@Service
public class JumpService {

    /** Сколько Учеников и Групп показывать в группе: остальное — числом. */
    static final int SHOWN = 20;

    private final CurrentUser currentUser;
    private final StudentService students;
    private final GroupService groups;
    private final ProblemService problems;

    public JumpService(CurrentUser currentUser, StudentService students, GroupService groups,
                       ProblemService problems) {
        this.currentUser = currentUser;
        this.students = students;
        this.groups = groups;
        this.problems = problems;
    }

    /**
     * Найденное по строке. Пустая строка — все действия роли и ничего
     * больше: искать Учеников по пустому — показать всех, для этого
     * есть их список.
     *
     * @param query набранное как есть, может быть {@code null}
     */
    public Jump find(String query) {
        User user = currentUser.account();
        boolean teacher = user.hasRole(Role.TEACHER);
        boolean administrator = user.hasRole(Role.ADMINISTRATOR);
        String text = query == null ? "" : query.strip();
        String normalized = normalize(text);
        List<JumpAction> actions = Arrays.stream(JumpAction.values())
                .filter(action -> action.offeredTo(teacher, administrator))
                .filter(action -> normalized.isEmpty() || action.matches(normalized))
                .toList();
        if (normalized.isEmpty()) {
            return new Jump(text, Found.none(), Found.none(), null, actions);
        }
        Found<Student> foundStudents = Found.none();
        Found<Group> foundGroups = Found.none();
        if (teacher) {
            // Только свои: сервис подставляет владельца (ADR-0027).
            foundStudents = Found.of(students.all().stream()
                    .filter(student -> normalize(student.name()).contains(normalized))
                    .toList());
            foundGroups = Found.of(groups.all().stream()
                    .filter(group -> normalize(group.name()).contains(normalized))
                    .toList());
        }
        return new Jump(text, foundStudents, foundGroups, byNumbers(text), actions);
    }

    /**
     * Задачи, если строка — одни номера; иначе {@code null}: «Иванов» —
     * не опечатка в номере, и называть «не разобрано» нечего (Р3).
     */
    private NumberedProblems byNumbers(String text) {
        ProblemNumbers numbers;
        try {
            numbers = ProblemNumbers.parse(text);
        } catch (IllegalArgumentException notNumbers) {
            return null;
        }
        return problems.byNumbers(numbers);
    }

    /** Строка для сравнения: без регистра, «ё» как «е», пробелы внутри — одним. */
    static String normalize(String text) {
        return text.strip().toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("\\s+", " ");
    }

    /**
     * Найденное строкой перехода.
     *
     * @param query    набранное, как было, — им заполняется поле
     * @param students свои Ученики, в имени которых есть набранное
     * @param groups   свои Группы, в имени которых есть набранное
     * @param problems Задачи по номерам либо {@code null}, если строка — не номера
     * @param actions  действия роли, найденные по слову
     */
    public record Jump(String query, Found<Student> students, Found<Group> groups,
                       NumberedProblems problems, List<JumpAction> actions) {

        public Jump {
            actions = List.copyOf(actions);
        }

        /** Набрано ли что-нибудь. */
        public boolean asked() {
            return !query.isEmpty();
        }

        /** Ничего не нашлось ни в одной группе — экран говорит это словом. */
        public boolean nothing() {
            return students.total() == 0 && groups.total() == 0 && actions.isEmpty()
                    && (problems == null || (problems.found().isEmpty() && problems.missing().isEmpty()));
        }
    }

    /**
     * Группа найденного с пределом {@link #SHOWN}.
     *
     * @param shown показываемые, не больше {@link #SHOWN}
     * @param total сколько нашлось всего
     */
    public record Found<T>(List<T> shown, int total) {

        public Found {
            shown = List.copyOf(shown);
        }

        static <T> Found<T> none() {
            return new Found<>(List.of(), 0);
        }

        static <T> Found<T> of(List<T> all) {
            return new Found<>(all.stream().limit(SHOWN).toList(), all.size());
        }

        /** Сколько нашлось сверх показанных — «и ещё N». */
        public int more() {
            return total - shown.size();
        }
    }
}
