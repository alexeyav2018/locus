package ru.locus.student;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import ru.locus.Addresses;
import ru.locus.ReturnTo;
import ru.locus.Sections;

/**
 * Экраны Учеников: список своих Учеников с формой заведения и карточка
 * с переименованием, Группами и удалением.
 *
 * Контроллер тонкий: разбор запроса и выбор шаблона, ни предметной логики,
 * ни проверок прав, ни обращений к репозиторию (standards.md, «Слои
 * и границы»). Права проверяет {@link StudentService} на каждой операции,
 * поэтому отказ происходит одинаково и при нажатии кнопки, и при обращении
 * по прямому адресу.
 *
 * Владельца контроллер <b>не знает</b>: ни из пути, ни из параметра, ни
 * из {@code CurrentUser}. Ученики — личный контур, и владельца подставляет
 * сервис (ADR-0027); появись он здесь — это был бы способ назначить
 * владельцем другого. Чужой Ученик неотличим от несуществующего:
 * {@link StudentNotFoundException} не перехватывается и отвечает 404
 * в обоих случаях.
 *
 * Экраны — на каркасе рабочего места (design.md tablet-student-mastery,
 * Р1): каждый адрес отдаёт обе панели, слева — список с отбором
 * {@link StudentQuery}, его несут переадресации действий вместе
 * с возвратом {@code from}.
 *
 * Признака роли для шаблонов тоже нет: экраны целиком доступны только
 * Учителю, и прятать на них нечего — Пользователь без роли до шаблона
 * не доходит.
 */
@Controller
public class StudentController {

    private final StudentService students;
    private final GroupService groups;

    public StudentController(StudentService students, GroupService groups) {
        this.students = students;
        this.groups = groups;
    }

    @GetMapping(Addresses.STUDENTS)
    public String list(@ModelAttribute("query") StudentQuery query, Model model) {
        return renderList(query, model);
    }

    /** Заводит Ученика и открывает его карточку; отказ — тот же список с сообщением. */
    @PostMapping(Addresses.STUDENTS)
    public String create(@RequestParam(required = false) String name,
                         @RequestParam(required = false) String from, Model model) {
        try {
            return atStudent(students.create(name).value(), StudentQuery.none(), from);
        } catch (IllegalArgumentException refusal) {
            model.addAttribute("error", refusal.getMessage());
            return renderList(StudentQuery.none(), model);
        }
    }

    /** Карточка Ученика: слева — список с отбором из адреса, справа — сам Ученик. */
    @GetMapping(Addresses.STUDENTS + "/{id}")
    public String student(@PathVariable long id, @ModelAttribute("query") StudentQuery query, Model model) {
        return renderStudent(new StudentId(id), query, model);
    }

    @PostMapping(Addresses.STUDENTS + "/{id}/name")
    public String rename(@PathVariable long id, @RequestParam(required = false) String name,
                         @ModelAttribute("query") StudentQuery query,
                         @RequestParam(required = false) String from, Model model) {
        StudentId studentId = new StudentId(id);
        try {
            students.rename(studentId, name);
        } catch (IllegalArgumentException refusal) {
            model.addAttribute("error", refusal.getMessage());
            return renderStudent(studentId, query, model);
        }
        return atStudent(id, query, from);
    }

    /**
     * Удаляет Ученика и возвращает к списку с тем же отбором: карточки
     * больше нет, а слева остаётся тот же список.
     */
    @PostMapping(Addresses.STUDENTS + "/{id}/deletion")
    public String delete(@PathVariable long id, @ModelAttribute("query") StudentQuery query,
                         @RequestParam(required = false) String from, Model model) {
        StudentId studentId = new StudentId(id);
        try {
            students.delete(studentId);
        } catch (StudentInUseException refusal) {
            model.addAttribute("error", refusal.getMessage());
            return renderStudent(studentId, query, model);
        }
        return "redirect:" + Sections.afterRemoval(Addresses.STUDENTS + "/" + id, from,
                ReturnTo.carried(query.link(Addresses.STUDENTS), from));
    }

    /**
     * Помечает Ученика выбывшим и возвращает на его карточку. Отбор списка
     * остаётся прежним: в списке действующих Ученик пропадает — так и видно,
     * что действие прошло.
     */
    @PostMapping(Addresses.STUDENTS + "/{id}/withdrawal")
    public String withdraw(@PathVariable long id, @ModelAttribute("query") StudentQuery query,
                           @RequestParam(required = false) String from) {
        students.withdraw(new StudentId(id));
        return atStudent(id, query, from);
    }

    /** Возвращает выбывшего Ученика в действующие и возвращает на его карточку. */
    @PostMapping(Addresses.STUDENTS + "/{id}/withdrawal/undo")
    public String restore(@PathVariable long id, @ModelAttribute("query") StudentQuery query,
                          @RequestParam(required = false) String from) {
        students.restore(new StudentId(id));
        return atStudent(id, query, from);
    }

    private String renderList(StudentQuery query, Model model) {
        model.addAttribute("query", query);
        model.addAttribute("pane", StudentPane.of(students, query));
        return "student/list";
    }

    private String renderStudent(StudentId id, StudentQuery query, Model model) {
        Student student = students.student(id);
        model.addAttribute("query", query);
        model.addAttribute("pane", StudentPane.of(students, query));
        model.addAttribute("student", student);
        model.addAttribute("groups", groups.groupsOf(student.id()));
        return "student/student";
    }

    private static String atStudent(long id, StudentQuery query, String from) {
        return "redirect:" + ReturnTo.carried(query.link(Addresses.STUDENTS + "/" + id), from);
    }
}
