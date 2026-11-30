package ru.locus.mastery;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import ru.locus.Addresses;
import ru.locus.student.StudentId;
import ru.locus.student.StudentPane;
import ru.locus.student.StudentQuery;
import ru.locus.student.StudentService;

/**
 * Экран Владения одного Ученика (`mastery-views`):
 * {@code GET /mastery?student=} — состояние Ученика целиком
 * ({@link MasteryService#overviewOf}).
 *
 * Своего адреса простановки у отметок нет: с `work-mastery-at-receipt`
 * они приходят в форме приёма Работы или в форме её вердикта и пишутся
 * тем же действием ({@code StudentWorkController}), одной транзакцией.
 * Второй дороги к тому же здесь не держится.
 *
 * Без параметра — к сводке Учеников: вход идёт от Ученика, как в Работы —
 * от Задания. Чужой Ученик — {@link ru.locus.student.StudentNotFoundException}
 * от сервиса, здесь не перехватывается. Контроллер тонкий (standards.md,
 * «Слои и границы»): права и владелец — в {@link MasteryService}.
 *
 * Экран — на каркасе рабочего места (design.md tablet-student-mastery, Р2):
 * слева тот же список Учеников, что у их карточек ({@link StudentPane}
 * с отбором {@link StudentQuery}), справа — Владение выбранного. Список
 * отдаёт {@link StudentService}, уже отфильтрованным по владельцу.
 */
@Controller
public class MasteryController {

    private final MasteryService mastery;
    private final StudentService students;

    public MasteryController(MasteryService mastery, StudentService students) {
        this.mastery = mastery;
        this.students = students;
    }

    @GetMapping(Addresses.MASTERY)
    public String overview(@RequestParam(required = false) Long student,
                           @ModelAttribute("query") StudentQuery query, Model model) {
        if (student == null) {
            return "redirect:" + query.link(Addresses.STUDENTS);
        }
        model.addAttribute("overview", mastery.overviewOf(new StudentId(student)));
        model.addAttribute("query", query);
        model.addAttribute("pane", StudentPane.of(students, query));
        return "mastery/student";
    }
}
