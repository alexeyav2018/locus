package ru.locus.work;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import ru.locus.Addresses;
import ru.locus.ReturnTo;
import ru.locus.assignment.AssignmentId;
import ru.locus.assignment.AssignmentService;
import ru.locus.assignment.ListedAssignment;
import ru.locus.mastery.MasteryService;
import ru.locus.mastery.MasteryStatus;
import ru.locus.problem.FoundProblem;
import ru.locus.problem.ProblemId;

/**
 * Экран приёма по Заданию (С5) — сборка модели для {@code work/assignment}.
 *
 * Вынесен из {@link StudentWorkController}, потому что экран рисуется
 * из многих его обработчиков: показ и отказ каждой формы — приёма,
 * вердикта с отметками Владения, файлов. Отказ показывается текстом
 * на том же экране, а не редиректом с параметром: модель у отказа та же,
 * что у показа, и собирать её в нескольких местах — разъехаться молча.
 * Отметки Владения своего экрана и адреса не имеют: ячейки стоят в форме
 * приёма и в блоке «Вердикт и владение» (`work-mastery-at-receipt`).
 *
 * Правила для контроллера действуют и здесь (standards.md, «Слои
 * и границы»): ни репозитория, ни хранилища, ни {@code CurrentUser} —
 * всё через сервисы, которые сами проверяют роль и подставляют владельца
 * (ADR-0027). Сторожит {@code StudentWorkControllerIsThinTest}.
 */
@Component
public class AssignmentScreen {

    private final StudentWorkService works;
    private final AssignmentService assignments;
    private final MasteryService mastery;

    public AssignmentScreen(StudentWorkService works,
                            AssignmentService assignments,
                            MasteryService mastery) {
        this.works = works;
        this.assignments = assignments;
        this.mastery = mastery;
    }

    /**
     * Наполняет модель и возвращает имя шаблона. Атрибут {@code error},
     * если он нужен, вызывающий кладёт сам — до или после, порядок
     * не важен.
     *
     * Экран на каркасе рабочего места (design.md tablet-works-warmup, Р1):
     * слева — Задачи состава с состоянием, справа — карточка выбранной
     * ({@code selected}) и ссылка на следующую по составу ({@code next}).
     * Без выбора и с Задачей не из состава карточка пуста: адрес собирается
     * из ссылок экрана, а Задание уже проверил сервис — отдельный отказ
     * ничего не защищает.
     *
     * Ячейки Владения ({@code cells}) — у каждой Задачи Задания: и в форме
     * приёма, и у принятой Работы; шкала ({@code statuses}) — для выбора
     * в форме. Введённое в отклонённую форму ({@code entered},
     * {@link EnteredReview}) кладёт вызывающий.
     *
     * @param selected выбранная Задача или {@code null}
     * @throws ru.locus.assignment.AssignmentNotFoundException чужое или
     *         несуществующее Задание — 404, как везде в личном контуре
     */
    public String render(AssignmentId id, ProblemId selected, Model model) {
        ListedAssignment listed = assignments.assignment(id);
        Map<ProblemId, StudentWork> byProblem = works.ofAssignment(id);
        Map<ProblemId, List<LinkedFile>> files = new LinkedHashMap<>();
        for (StudentWork work : byProblem.values()) {
            files.put(work.problem(), works.filesOf(work));
        }
        List<FoundProblem> problems = assignments.problemsOf(listed.assignment());
        FoundProblem chosen = null;
        FoundProblem next = null;
        for (int i = 0; i < problems.size(); i++) {
            if (problems.get(i).problem().id().equals(selected)) {
                chosen = problems.get(i);
                next = i + 1 < problems.size() ? problems.get(i + 1) : null;
            }
        }
        model.addAttribute("listed", listed);
        model.addAttribute("problems", problems);
        model.addAttribute("selected", chosen);
        model.addAttribute("next", next);
        model.addAttribute("works", byProblem);
        model.addAttribute("files", files);
        model.addAttribute("verdicts", Verdict.values());
        model.addAttribute("today", works.today());
        model.addAttribute("cells", mastery.cellsOf(id));
        model.addAttribute("statuses", MasteryStatus.values());
        return "work/assignment";
    }

    /**
     * Адрес карточки Задачи на экране приёма — после удавшегося действия
     * любой из форм экран остаётся на той же Задаче, с тем же возвратом
     * (ADR-0060).
     *
     * @param from присланный возврат, может быть {@code null}
     */
    public static String redirectTo(AssignmentId id, ProblemId problem, String from) {
        return "redirect:" + ReturnTo.carried(Addresses.WORKS + "?assignment=" + id.value()
                + "&problem=" + problem.value(), from);
    }
}
