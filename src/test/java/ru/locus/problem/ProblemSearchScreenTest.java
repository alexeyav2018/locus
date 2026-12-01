package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestLibrary;
import ru.locus.dictionary.CharacteristicId;
import ru.locus.dictionary.CharacteristicService;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.dictionary.SolutionMethodService;
import ru.locus.file.FileType;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.taxonomy.TaxonomyService;
import ru.locus.user.Role;

/**
 * Экран поиска: форма условий, найденное под ней и возврат условий в форму.
 *
 * Сравнивается видимый человеку текст, а не разметка целиком: сравнение всей
 * страницы ломается от переноса строки и от лишнего пробела, и чинить его
 * приходится на каждой правке шаблона (antipatterns.md, «Сравнение разметки
 * страницы целиком»). Исключение — отметки {@code selected} и {@code checked}:
 * они человеку видны, а в тексте страницы их нет вовсе, поэтому искать их
 * приходится в разметке — но точечно, вокруг своего поля.
 *
 * Отбор как таковой проверен ниже, в {@code ProblemSearchRepositoryTest}
 * и {@code ProblemSearchTest}. Здесь проверяется ровно то, что добавляет
 * экран: условия доехали из адреса до поиска, найденное показано, условия
 * вернулись в форму.
 *
 * Ходит сюда Учитель, а не Администратор: поиск делается ради него, и роль
 * ему для этого не нужна. Обстановку при этом заводит Администратор — иначе
 * {@link ProblemService#create} откажет по правам.
 *
 * Тесты идут на одной базе, поэтому каждый заводит обстановку себе сам
 * и сужает поиск своим узлом там, где сравнивает список целиком.
 */
class ProblemSearchScreenTest extends IntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private ProblemService problems;

    @Autowired
    private TaxonomyService taxonomy;

    @Autowired
    private SolutionMethodService methods;

    @Autowired
    private CharacteristicService characteristics;

    @BeforeEach
    void logIn() {
        LoggedIn.as(Role.ADMINISTRATOR);
    }

    @AfterEach
    void logOut() {
        LoggedIn.nobody();
    }

    /**
     * Сценарий «Способ по умолчанию»: экран открывается вошедшим Учителем,
     * и у обоих условий отмечено «любое из».
     *
     * Умолчание расширяющее не по вкусу: сужающее показало бы меньше, чем
     * есть, и этого не видно (ADR-0031). Проверяются оба условия — умолчание,
     * поставленное одному и забытое другому, выглядело бы работающим.
     */
    @Test
    void searchScreenOpensWithBothModesSetToAny() {
        String page = teacher().get("/problems").body();

        assertThat(page).contains("Поиск Задач").contains("все сразу").contains("любое из");
        assertThat(checkedMode(page, "methodMode"))
                .as("умолчание у Методов — расширяющее")
                .isEqualTo("ANY");
        assertThat(checkedMode(page, "characteristicMode"))
                .as("умолчание у Характеристик — расширяющее")
                .isEqualTo("ANY");
    }

    /**
     * Сценарий «Отбор по Разделу находит Задачи дальних потомков» — с экрана.
     *
     * Задача висит на три уровня ниже выбранного узла: на глубине один
     * «обошли только детей» неотличимо от правильного ответа.
     */
    @Test
    void searchBySectionShowsProblemOfADistantDescendant() {
        TaxonomyNodeId section = library.topic();
        TaxonomyNodeId deep = library.topic(library.topic(library.topic(section)));
        ProblemId problem = library.problem(List.of(deep), List.of(library.method()), List.of(), ExamPart.SECOND);

        String page = teacher().get("/problems?node=" + section.value()).body();

        assertThat(page).contains("№ " + problem.value()).contains("Найдено Задач: 1");
    }

    /** Сценарий «Условий не задано»: показаны заведённые Задачи. */
    @Test
    void searchWithoutConditionsShowsTheProblemsOfTheLibrary() {
        ProblemId first = library.problem(library.topic());
        ProblemId second = library.problem(library.topic());

        String page = teacher().get("/problems").body();

        assertThat(page).contains("№ " + first.value()).contains("№ " + second.value());
    }

    /**
     * Сценарии «Все сразу» и «Любое из» — с экрана, на одной и той же
     * обстановке: разница между списками должна получаться от переключателя,
     * а не от разных Задач.
     */
    @Test
    void allModeNarrowsTheListAndAnyModeWidensIt() {
        TaxonomyNodeId topic = library.topic();
        SolutionMethodId first = library.method();
        SolutionMethodId second = library.method();
        ProblemId both = library.problem(List.of(topic), List.of(first, second), List.of(), ExamPart.SECOND);
        ProblemId onlyFirst = library.problem(List.of(topic), List.of(first), List.of(), ExamPart.SECOND);
        String conditions = "/problems?node=" + topic.value()
                + "&method=" + first.value() + "&method=" + second.value() + "&methodMode=";

        String narrowed = teacher().get(conditions + "ALL").body();
        String widened = teacher().get(conditions + "ANY").body();

        assertThat(narrowed)
                .contains("№ " + both.value())
                .doesNotContain("№ " + onlyFirst.value())
                .contains("Найдено Задач: 1");
        assertThat(widened)
                .contains("№ " + both.value())
                .contains("№ " + onlyFirst.value())
                .contains("Найдено Задач: 2");
    }

    /**
     * Сценарий «Ничего не найдено»: пустой результат назван словами.
     *
     * Пустая страница читалась бы как поломка, а «все сразу» на двух Методах
     * возвращает пусто совершенно законно.
     */
    @Test
    void emptyResultIsSaidInWordsAndNotShownAsAnEmptyPage() {
        TaxonomyNodeId topic = library.topic();
        SolutionMethodId chosen = library.method();
        SolutionMethodId never = library.method();
        library.problem(List.of(topic), List.of(chosen), List.of(), ExamPart.SECOND);

        String page = teacher().get("/problems?node=" + topic.value()
                + "&method=" + chosen.value() + "&method=" + never.value() + "&methodMode=ALL").body();

        assertThat(page)
                .contains("По этим условиям Задач нет.")
                .doesNotContain("Найдено Задач:");
    }

    /**
     * Сценарий «Строка результата»: номер, Часть и вся разметка —
     * именами, а Темы полными путями.
     */
    @Test
    void resultRowShowsNumberPartAndMarkupByName() {
        TaxonomyNodeId section = library.topic();
        TaxonomyNodeId topic = library.topic(section);
        SolutionMethodId method = library.method();
        CharacteristicId characteristic = library.characteristic();
        ProblemId problem = problems.create(ExamPart.SECOND,
                List.of(topic), List.of(method), List.of(characteristic),
                new UploadedFile(TestLibrary.pdf(), FileType.PDF),
                new UploadedFile(TestLibrary.pdf(), FileType.PDF));

        String page = teacher().get("/problems?node=" + topic.value()).body();

        assertThat(page)
                .contains("№ " + problem.value())
                .contains("вторая часть")
                .as("Тема названа полным путём: одинаковые имена под разными родителями законны")
                .contains("Темы: " + taxonomy.node(section).name() + " / " + taxonomy.node(topic).name())
                .contains("Методы: " + methods.method(method).name())
                .contains("Характеристики: " + characteristics.characteristic(characteristic).name())
                .as("строка открывает Задачу справа тем же поиском (tablet-search-issue, Р1)")
                .contains("href=\"/problems?node=" + topic.value() + "&amp;problem=" + problem.value() + "\"");
    }

    /**
     * Сценарий «Условия видны вместе с результатом».
     *
     * Не удобство: один и тот же набор условий даёт при разных способах
     * разные списки, и оба выглядят правдоподобно. Не видя способа, учитель
     * не знает, каким прочтением получил свои строки.
     */
    @Test
    void chosenConditionsComeBackToTheFormSelectedAndChecked() {
        TaxonomyNodeId topic = library.topic();
        SolutionMethodId first = library.method();
        SolutionMethodId second = library.method();
        CharacteristicId characteristic = library.characteristic();
        library.problem(List.of(topic), List.of(first, second), List.of(characteristic), ExamPart.FIRST);

        String page = teacher().get("/problems?node=" + topic.value()
                + "&method=" + first.value() + "&method=" + second.value() + "&methodMode=ALL"
                + "&characteristic=" + characteristic.value() + "&characteristicMode=ANY"
                + "&part=FIRST").body();

        assertThat(selected(page, "node")).containsExactly(String.valueOf(topic.value()));
        assertThat(selected(page, "method"))
                .containsExactlyInAnyOrder(String.valueOf(first.value()), String.valueOf(second.value()));
        assertThat(selected(page, "characteristic")).containsExactly(String.valueOf(characteristic.value()));
        assertThat(selected(page, "part")).containsExactly("FIRST");
        assertThat(checkedMode(page, "methodMode")).isEqualTo("ALL");
        assertThat(checkedMode(page, "characteristicMode"))
                .as("способы у Методов и Характеристик независимы")
                .isEqualTo("ANY");
    }

    /**
     * Задача 3.4: с экрана дерева ведёт ссылка на поиск по выбранному узлу.
     *
     * Ссылка нужна именно с узлом: поиск, открытый на всей библиотеке, терял
     * бы место, где учитель стоял, и тот выбирал бы узел заново — в списке
     * из сотни путей.
     */
    @Test
    void treeScreenLinksToSearchAtTheChosenNode() {
        TaxonomyNodeId topic = library.topic();

        String tree = teacher().get("/taxonomy?node=" + topic.value()).body();

        assertThat(tree)
                .contains("Искать по библиотеке")
                .contains("/problems?node=" + topic.value());
    }

    /**
     * Отмеченный способ соединения — тот, у чьей радиокнопки стоит
     * {@code checked}. Ищется он в разметке, потому что в тексте страницы
     * отметки нет: человек видит точку, а тест — атрибут.
     */
    private static String checkedMode(String page, String field) {
        Matcher radio = Pattern.compile(
                "name=\"" + field + "\" value=\"(\\w+)\"( checked=\"checked\")?").matcher(oneLine(page));
        String checked = null;
        while (radio.find()) {
            if (radio.group(2) != null) {
                checked = radio.group(1);
            }
        }
        return checked;
    }

    /**
     * Выбранные значения одного списка. Список берётся свой, а не вся
     * страница: варианты разных списков нумеруются своими
     * последовательностями, и совпадение номеров между ними — обычное дело.
     */
    private static List<String> selected(String page, String field) {
        String markup = oneLine(page);
        int start = markup.indexOf("name=\"" + field + "\"");
        assertThat(start).as("на странице есть список «" + field + "»").isNotNegative();
        String list = markup.substring(start, markup.indexOf("</select>", start));
        Matcher option = Pattern.compile("value=\"([^\"]*)\" selected=\"selected\"").matcher(list);
        return option.results().map(found -> found.group(1)).toList();
    }

    /**
     * Спека assignments, «От найденного к выдаче»: у Учителя у каждой
     * найденной Задачи есть отметка, а под списком — переход к форме выдачи.
     * Отметка ищется в разметке, как {@code checked}: человеку она видна,
     * а в тексте страницы её нет.
     */
    @Test
    void teacherSeesAMarkAtEachFoundProblemAndTheWayToIssue() {
        ProblemId first = library.problem(library.topic());
        ProblemId second = library.problem(library.topic());

        String page = teacher().get("/problems").body();

        assertThat(page)
                .contains("name=\"problem\"")
                .contains("value=\"" + first.value() + "\"")
                .contains("value=\"" + second.value() + "\"")
                .contains("action=\"/assignments/new\"")
                .contains("Выдать ДЗ");
    }

    /**
     * Спека assignments, «Выдача Администратору без роли Учителя
     * не предлагается»: Задачи те же, поиск тот же, а отметок и перехода
     * к выдаче нет — выдавать ему некому.
     */
    @Test
    void administratorWithoutTheTeacherRoleSeesNeitherMarksNorTheWayToIssue() {
        ProblemId problem = library.problem(library.topic());
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = new Browser(port);
        browser.logIn(administrator.login(), administrator.password());

        String page = browser.get("/problems").body();

        assertThat(page)
                .contains("№ " + problem.value())
                .doesNotContain("name=\"problem\"")
                .doesNotContain("/assignments/new")
                .doesNotContain("Выдать ДЗ");
    }

    /**
     * Сценарий «Подбор задач под пробел» (ADR-0060): поиск, открытый
     * со страницы Владения, показывает «назад» на неё, а форма отбора
     * идёт методом GET и несёт возврат скрытым полем — адрес действия
     * GET-формы браузер отбрасывает. «Сбросить» несёт возврат в ссылке.
     */
    @Test
    void comingWithAReturnShowsBackAndTheFilterFormCarriesIt() {
        String page = teacher().get("/problems?from=/mastery?student%3D5").body();

        assertThat(page).as("«назад» ведёт туда, откуда пришли")
                .contains("<a href=\"/mastery?student=5\">← Назад</a>");
        assertThat(filterForm(page)).as("отбор сохраняет возврат")
                .contains("<input type=\"hidden\" name=\"from\" value=\"/mastery?student=5\">")
                .contains("href=\"/problems?from=%2Fmastery%3Fstudent%3D5\"");
    }

    /** Поиск — раздел шапки: без возврата ни «назад», ни скрытого поля. */
    @Test
    void withoutAReturnThereIsNoBackAndNoHiddenReturn() {
        String page = teacher().get("/problems").body();

        assertThat(page).doesNotContain("← Назад");
        assertThat(filterForm(page)).doesNotContain("name=\"from\"")
                .contains("href=\"/problems\"");
    }

    /**
     * Сценарии «Задача во всю ширину» и «Найденное справа, формы слева»
     * (search-results-right, Р1, Р4): выбранная Задача — тот же адрес
     * поиска с {@code problem}, своей секцией после форм и найденного; в ней
     * условие картинками страниц, «Показать ученику», а решение только
     * ссылкой; найденное — справа от форм, своей секцией с полосой выдачи.
     */
    @Test
    void chosenProblemOpensWholeWidthAndTheFoundStayBeneath() {
        TaxonomyNodeId topic = library.topic();
        ProblemId chosen = problems.create(ExamPart.SECOND,
                List.of(topic), List.of(library.method()), List.of(),
                new UploadedFile(TestLibrary.renderablePdf(2), FileType.PDF),
                new UploadedFile(TestLibrary.renderablePdf(1), FileType.PDF));
        ProblemId other = library.problem(topic);

        String page = teacher().get("/problems?node=" + topic.value() + "&problem=" + chosen.value()).body();
        String card = page.substring(page.indexOf("id=\"card\""));
        String list = page.substring(0, page.indexOf("id=\"card\""));

        assertThat(card).contains("class=\"card-body\"")
                .contains("№ " + chosen.value())
                .contains("src=\"/problems/" + chosen.value() + "/condition/pages/1\"")
                .contains("src=\"/problems/" + chosen.value() + "/condition/pages/2\"")
                .contains("href=\"/problems/" + chosen.value() + "/show?from=")
                .contains("Показать ученику")
                .as("решение рядом с условием не рисуется — только ссылкой")
                .doesNotContain("/solution/pages/")
                .contains("href=\"/problems/" + chosen.value() + "/solution?from=")
                .as("«← Назад» — тот же поиск без выбранной Задачи")
                .contains("← Назад")
                .contains("href=\"/problems?node=" + topic.value() + "\"");
        String forms = list.substring(0, list.indexOf("pane--found"));
        String found = list.substring(list.indexOf("pane--found"));
        assertThat(forms).contains("search-numbers").doesNotContain("Найдено Задач");
        assertThat(found).contains("№ " + other.value()).contains("№ " + chosen.value())
                .contains("Найдено Задач: 2")
                .as("полоса выдачи — в секции найденного")
                .contains("id=\"issue\"");
    }

    /** Сценарий «Задача справа при поиске по номерам». */
    @Test
    void chosenProblemKeepsTheNumbersSearch() {
        TaxonomyNodeId topic = library.topic();
        ProblemId one = library.problem(topic);
        ProblemId two = library.problem(topic);

        String page = teacher().get("/problems?numbers=" + one.value() + "%2C" + two.value()
                + "&problem=" + two.value()).body();

        assertThat(page).contains("Найдено Задач: 2")
                .contains("href=\"/problems?numbers=" + one.value() + "," + two.value()
                        + "&amp;problem=" + one.value() + "\"")
                .contains("<h2>№ " + two.value() + "</h2>");
    }

    /** Сценарии «Без выбора Задача не открыта» и «Выбранной Задачи нет в библиотеке» (Р5). */
    @Test
    void withoutAChoiceOrWithAnUnknownOneTheCardIsEmpty() {
        TaxonomyNodeId topic = library.topic();
        ProblemId problem = library.problem(topic);

        for (String address : new String[] {"/problems?node=" + topic.value(),
                "/problems?node=" + topic.value() + "&problem=999999"}) {
            String page = teacher().get(address).body();

            assertThat(page).as(address)
                    .doesNotContain("Выберите Задачу слева")
                    .doesNotContain("class=\"card-body\"")
                    .contains("№ " + problem.value());
        }
    }

    /**
     * Сценарий «Отметки и выбор Задачи различны» (Р2): отметка — галочка
     * формы выдачи в своей метке, рядом — ссылка на просмотр; внизу полоса
     * выдачи с подсказкой, которую скрипт заменяет числом отмеченного.
     */
    @Test
    void pickIsSeparateFromTheLinkToTheProblem() {
        TaxonomyNodeId topic = library.topic();
        ProblemId problem = library.problem(topic);

        String page = teacher().get("/problems?node=" + topic.value()).body();
        String row = page.substring(page.indexOf("id=\"found-" + problem.value() + "\""));
        row = row.substring(0, row.indexOf("</li>"));

        assertThat(row).contains("<label class=\"pick\"")
                .contains("name=\"problem\" form=\"issue\"")
                .contains("up-target=\"#card\"");
        assertThat(row.indexOf("</label>")).as("галочка не внутри ссылки")
                .isLessThan(row.indexOf("<a "));
        assertThat(page).contains("data-picked=\"issue\"")
                .contains("Выдать ДЗ").contains("Провести Разминку");
    }

    /**
     * Сценарии «Без запомненного — правило сервера» и «Число номеров
     * в заголовке» (search-blocks-remember): оба блока — раскрываемые,
     * с ключом памяти; номера сервер раскрывает всегда, условия — пока
     * их нет и поиск не по номерам.
     */
    @Test
    void bothSearchBlocksAreRememberedFoldsWithTheServerRule() {
        TaxonomyNodeId topic = library.topic();
        ProblemId one = library.problem(topic);
        ProblemId two = library.problem(topic);

        String bare = teacher().get("/problems").body();
        assertThat(block(bare, "search-numbers")).contains(" open")
                .contains("<summary>Номера Задач</summary>");
        assertThat(block(bare, "search-conditions")).contains(" open")
                .contains("<summary>Условия разметки</summary>");

        String byNumbers = teacher().get("/problems?numbers=" + one.value() + "%2C" + two.value()
                + "%2C" + one.value()).body();
        assertThat(block(byNumbers, "search-numbers")).contains(" open")
                .contains("<summary>Номера Задач · 2</summary>");
        assertThat(block(byNumbers, "search-conditions")).doesNotContain(" open");

        String byNode = teacher().get("/problems?node=" + topic.value()).body();
        assertThat(block(byNode, "search-numbers")).contains(" open");
        assertThat(block(byNode, "search-conditions")).doesNotContain(" open")
                .contains("<summary>Условия разметки · 1</summary>");
    }

    /** Открывающий тег блока с ключом памяти и его заголовок. */
    private static String block(String page, String key) {
        int start = page.lastIndexOf("<details", page.indexOf("data-remember=\"" + key + "\""));
        return page.substring(start, page.indexOf("</summary>", start) + "</summary>".length());
    }

    /** Обе формы левой колонки — номеров и разметки: возврат несут обе. */
    private static String filterForm(String page) {
        int start = page.indexOf("class=\"search-numbers");
        int numbersEnd = page.indexOf("</form>", start);
        return page.substring(start, page.indexOf("</form>", numbersEnd + 1));
    }

    /**
     * Сценарий «Номера в любой смеси разделителей» (ADR-0064): Задачи
     * по убыванию номера, поле номеров заполнено, форма разметки пуста.
     */
    @Test
    void numbersInAnyMixOfSeparatorsFindExactlyThoseProblemsDescending() {
        TaxonomyNodeId topic = library.topic();
        ProblemId low = library.problem(topic);
        ProblemId middle = library.problem(topic);
        ProblemId high = library.problem(topic);
        String typed = high.value() + ", " + low.value() + ";" + middle.value();

        String page = teacher().get("/problems?numbers=" + encoded(typed)).body();

        assertThat(page).contains("Найдено Задач: 3");
        assertDescending(page, high, middle, low);
        assertThat(page).as("поле номеров заполнено тем, что ввели").contains(">" + typed + "</textarea>");
        assertThat(selected(page, "node")).as("форма разметки пуста").isEmpty();
        assertThat(selected(page, "method")).isEmpty();
    }

    /** Сценарий «Номера отменяют условия разметки»: узел из того же адреса не действует. */
    @Test
    void numbersOverrideMarkupConditionsInTheSameAddress() {
        TaxonomyNodeId narrow = library.topic();
        ProblemId inside = library.problem(narrow);
        ProblemId outsideFirst = library.problem(library.topic());
        ProblemId outsideSecond = library.problem(library.topic());

        String page = teacher().get("/problems?node=" + narrow.value() + "&numbers="
                + encoded(inside.value() + " " + outsideFirst.value() + " " + outsideSecond.value())).body();

        assertThat(page).contains("Найдено Задач: 3");
        assertDescending(page, outsideSecond, outsideFirst, inside);
    }

    /** Сценарий «Номера нет в библиотеке»: найденное показано, пропавший назван. */
    @Test
    void missingNumberIsNamedAndDoesNotHideTheFound() {
        ProblemId present = library.problem(library.topic());
        long absent = present.value() + 1_000_000;

        String page = teacher().get("/problems?numbers=" + encoded(present.value() + ", " + absent)).body();

        assertThat(page)
                .contains("№ " + present.value())
                .contains("Найдено Задач: 1")
                .contains("Нет в библиотеке: " + absent);
    }

    /** Сценарий «Посторонний кусок»: отказ называет его, результата нет. */
    @Test
    void foreignPieceIsRefusedByName() {
        String page = teacher().get("/problems?numbers=" + encoded("3, пять")).body();

        assertThat(page).contains("Не разобрано: «пять»").doesNotContain("Найдено Задач:")
                .doesNotContain("По этим условиям Задач нет.");
    }

    /** Сценарий «Пустое поле номеров»: отказ, а не вся библиотека. */
    @Test
    void emptyNumbersFieldIsRefused() {
        library.problem(library.topic());

        String page = teacher().get("/problems?numbers=").body();

        assertThat(page).contains("Не задано ни одного номера").doesNotContain("Найдено Задач:");
    }

    /** Поиск по условиям разметки тоже идёт по убыванию номера (ADR-0064). */
    @Test
    void markupSearchGoesByDescendingNumber() {
        TaxonomyNodeId topic = library.topic();
        ProblemId older = library.problem(topic);
        ProblemId newer = library.problem(topic);

        String page = teacher().get("/problems?node=" + topic.value()).body();

        assertDescending(page, newer, older);
    }

    private static void assertDescending(String page, ProblemId... expected) {
        List<Integer> positions = java.util.Arrays.stream(expected)
                .map(problem -> position(page, problem))
                .toList();
        assertThat(positions).as("каждая Задача показана").doesNotContain(-1);
        assertThat(positions).as("по убыванию номера").isSorted();
    }

    /** Место номера на странице; граница после числа — чтобы «№ 10» не нашлось внутри «№ 105». */
    static int position(String page, ProblemId problem) {
        Matcher number = Pattern.compile("№ " + problem.value() + "(?!\\d)").matcher(page);
        return number.find() ? number.start() : -1;
    }

    private static String encoded(String text) {
        return java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * Разметка в одну строку с одиночными пробелами. Thymeleaf переносит
     * подставленный атрибут на новую строку — ровно туда, где стоял
     * {@code th:selected} в шаблоне, — и образец, написанный с одним
     * пробелом, перестал бы совпадать от переноса в шаблоне, а не от порчи
     * страницы.
     */
    private static String oneLine(String page) {
        return page.replaceAll("\\s+", " ");
    }

    private Browser teacher() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        return browser;
    }
}
