package ru.locus.problem;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import ru.locus.Addresses;
import ru.locus.dictionary.CharacteristicId;
import ru.locus.dictionary.CharacteristicService;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.dictionary.SolutionMethodService;
import ru.locus.file.FilePages;
import ru.locus.file.FileView;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.taxonomy.TaxonomyService;
import ru.locus.user.CurrentUser;
import ru.locus.user.Role;

/**
 * Экран поиска Задач по разметке: форма условий сверху, найденное под ней.
 *
 * Условия передаются параметрами запроса, форма идёт методом {@code GET},
 * и результат поиска получает собственный адрес: его можно сохранить,
 * переслать и вернуться к нему кнопкой «назад» — для подбора Задач
 * к контрольной это ровно то, что нужно. Отправка {@code POST} дала бы
 * страницу без адреса (design.md, «Экран — GET /problems, условия в адресе»).
 *
 * Множественный выбор приходит повторяющимся параметром
 * ({@code ?method=3&method=7}), который Spring сам собирает в список.
 * Скрипта для этого не нужно, и ограничение ADR-0020 не задевается.
 *
 * Контроллер отдельный, а не шестая операция {@link ProblemController}:
 * тот и без того ведёт заведение, правку, просмотр, замену обоих файлов
 * и снятие. Общий путь {@code /problems} у {@code GET} здесь и {@code POST}
 * там законен и означает ровно то, что означает: один ресурс, разные
 * действия.
 *
 * Контроллер тонкий: разбор запроса и выбор шаблона, ни предметной логики,
 * ни проверок прав, ни обращений к репозиторию (standards.md, «Слои
 * и границы»). Отбор, обход поддерева и перевод разметки в имена делает
 * {@link ProblemService#search}; здесь только собирается {@link ProblemFilter}
 * из параметров и наполняются списки выбора.
 *
 * Прав поиску не добавляется: вход уже потребован грубым рубежом
 * {@code SecurityConfig}, а роль Администратора запретила бы поиск Учителю,
 * то есть тому, ради кого он делается. Фильтра по владельцу здесь нет
 * и быть не может — Задачи общие (ADR-0027).
 *
 * Единственное, что зависит от вошедшего, — признак {@code teacher}
 * для шаблона, как у {@code HomeController}: Учителю у найденного
 * показываются отметки и переход к выдаче Задания, прочим — нет
 * (спека assignments, «Выдача начинается с поиска по библиотеке»).
 * Это признак роли, а не владелец: сам поиск от него не меняется.
 *
 * Экран — страница рабочего места (design.md tablet-search-issue, Р1):
 * слева формы и найденное, справа выбранная Задача ({@code problem}
 * к тому же адресу поиска). Адреса строк и «К списку» собирает
 * {@link SearchQuery}.
 *
 * Вторая форма того же экрана — «Номера Задач» (ADR-0064): параметр
 * {@code numbers} — прямой выбор, отменяющий условия разметки. Это
 * не пятое условие фильтра, а другой способ сказать, какие Задачи нужны,
 * поэтому при нём фильтр пуст, а разметка из того же адреса не читается.
 */
@Controller
public class ProblemSearchController {

    private final ProblemService problems;
    private final TaxonomyService taxonomy;
    private final SolutionMethodService methods;
    private final CharacteristicService characteristics;
    private final CurrentUser currentUser;
    private final FilePages filePages;

    public ProblemSearchController(ProblemService problems,
                                   TaxonomyService taxonomy,
                                   SolutionMethodService methods,
                                   CharacteristicService characteristics,
                                   CurrentUser currentUser,
                                   FilePages filePages) {
        this.filePages = filePages;
        this.problems = problems;
        this.taxonomy = taxonomy;
        this.methods = methods;
        this.characteristics = characteristics;
        this.currentUser = currentUser;
    }

    /**
     * Поиск. Все условия необязательны: экран, открытый без единого
     * параметра, показывает всю библиотеку — это тот же поиск без условий,
     * а не особый случай «ещё не искали».
     *
     * Узла, которого нет, здесь не пропускают молча: отказ приходит
     * из рубрикатора и показывается вместо результата. Пустой список
     * на его месте был бы неотличим от честного «ничего не нашлось»
     * (дельта спеки, сценарий «Узла не существует»).
     */
    @GetMapping(Addresses.PROBLEMS)
    public String search(@RequestParam(required = false) Long node,
                         @RequestParam(name = "method", required = false) List<Long> methodIds,
                         @RequestParam(required = false) MatchMode methodMode,
                         @RequestParam(name = "characteristic", required = false) List<Long> characteristicIds,
                         @RequestParam(required = false) MatchMode characteristicMode,
                         @RequestParam(required = false) ExamPart part,
                         @RequestParam(required = false) String numbers,
                         @RequestParam(required = false) Long problem,
                         Model model) {
        showChosen(problem, model);
        if (numbers != null) {
            return byNumbers(numbers, model);
        }
        ProblemFilter filter = new ProblemFilter(
                node == null ? null : new TaxonomyNodeId(node),
                methodIds(methodIds), methodMode,
                characteristicIds(characteristicIds), characteristicMode,
                part);
        fillChoices(model);
        model.addAttribute("filter", filter);
        model.addAttribute("query", SearchQuery.of(filter));
        model.addAttribute("teacher", currentUser.account().hasRole(Role.TEACHER));
        try {
            showFound(problems.search(filter), model);
        } catch (IllegalArgumentException refusal) {
            model.addAttribute("error", refusal.getMessage());
        }
        return "problem/search";
    }

    /**
     * Прямой выбор по номерам (ADR-0064): ровно эти Задачи, условия
     * разметки не действуют — форма разметки показывается пустой, чтобы
     * не утверждать, будто результат ими отобран.
     *
     * Пустое поле — отказ, а не вся библиотека: отправив форму номеров,
     * учитель просил выбор, и вся библиотека на его месте выглядела бы
     * правдоподобным ответом. Ненайденные номера называются отдельно
     * и найденных не отменяют.
     */
    private String byNumbers(String numbers, Model model) {
        fillChoices(model);
        model.addAttribute("filter", ProblemFilter.empty());
        model.addAttribute("numbers", numbers);
        model.addAttribute("query", SearchQuery.ofNumbers(numbers));
        model.addAttribute("teacher", currentUser.account().hasRole(Role.TEACHER));
        try {
            NumberedProblems result = problems.byNumbers(ProblemNumbers.parse(numbers));
            showFound(result.found(), model);
            model.addAttribute("missing", result.missing());
        } catch (IllegalArgumentException refusal) {
            model.addAttribute("error", refusal.getMessage());
        }
        return "problem/search";
    }

    /**
     * Задача справа (design.md tablet-search-issue, Р1): та же запись
     * {@link FoundProblem}, что у строки найденного, и картинки страниц
     * условия — те же, что у страницы просмотра условия (ADR-0052).
     * Решения в карточке нет: планшет поворачивают к ученику.
     *
     * <p>Задачи, которой нет в библиотеке, — пустая карточка, а не отказ:
     * адрес собран ссылками экрана, а Задачи общие, защищать здесь нечего.
     * Найденное слева при этом показывается как обычно.
     */
    private void showChosen(Long id, Model model) {
        if (id == null) {
            return;
        }
        ProblemId chosen = new ProblemId(id);
        FoundProblem found;
        try {
            found = problems.problems(List.of(chosen)).getFirst();
        } catch (IllegalArgumentException missing) {
            return;
        }
        Problem problem = found.problem();
        FileView view = filePages.view("Условие — Задача № " + problem.number(),
                problems.conditionLink(chosen).toString(), problem.conditionFile(),
                Addresses.PROBLEMS + "/" + id + "/condition", Addresses.PROBLEMS + "/" + id);
        model.addAttribute("chosen", found);
        model.addAttribute("view", view);
    }

    /** Найденное одинаково показывается при любом способе поиска. */
    private static void showFound(List<FoundProblem> found, Model model) {
        model.addAttribute("found", found);
        model.addAttribute("foundCount", found.size());
        model.addAttribute("textlessCount",
                found.stream().filter(problem -> !problem.hasText()).count());
    }

    /**
     * Из чего выбирают условия.
     *
     * Узлы — <b>все</b> ({@code paths()}), а не только Темы: и Раздел
     * законное условие поиска, потому что здесь он не носитель Задач,
     * а способ назвать их множество. Тем он отличается от формы разметки,
     * где выбирают из {@code topicPaths()}: разметить Задачу Разделом
     * нельзя (инвариант 10).
     *
     * Методы Темы отдельным списком, как в форме разметки, здесь не идут:
     * Тема ещё не выбрана — её как раз и ищут.
     */
    private void fillChoices(Model model) {
        model.addAttribute("paths", taxonomy.paths());
        model.addAttribute("methods", methods.all());
        model.addAttribute("characteristics", characteristics.all());
        model.addAttribute("parts", ExamPart.values());
        model.addAttribute("modes", MatchMode.values());
    }

    private static List<SolutionMethodId> methodIds(List<Long> values) {
        return values == null ? List.of() : values.stream().map(SolutionMethodId::new).toList();
    }

    private static List<CharacteristicId> characteristicIds(List<Long> values) {
        return values == null ? List.of() : values.stream().map(CharacteristicId::new).toList();
    }
}
