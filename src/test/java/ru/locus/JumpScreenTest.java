package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.problem.ProblemId;
import ru.locus.student.GroupId;
import ru.locus.student.GroupRepository;
import ru.locus.student.StudentId;
import ru.locus.student.StudentRepository;
import ru.locus.user.Role;

/**
 * Строка перехода (design.md command-palette, Р3): что находится по части
 * имени, по номерам и по слову, и что видит каждая роль.
 *
 * Изоляция по владельцу — отдельно, в {@link JumpIsFilteredByOwnerTest}.
 */
class JumpScreenTest extends IntegrationTest {

    /** Номер, которого в библиотеке нет: тесты заводят Задачи с малыми номерами. */
    private static final long MISSING = 987_654_321L;

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private StudentRepository students;

    @Autowired
    private GroupRepository groups;

    @Test
    void theRailOffersTheLineToBothRoles() {
        for (Role role : Role.values()) {
            String home = loggedIn(accounts.settled(role)).get("/").body();
            assertThat(home).as("пункт «Перейти» у роли %s", role)
                    .contains("href=\"/go\"")
                    .contains("Перейти");
        }
    }

    /** На странице строки отмечен её пункт полосы: раздел «go» разобран по адресу. */
    @Test
    void theLinePageMarksItsRailItem() {
        String page = loggedIn(accounts.settled(Role.TEACHER)).get("/go").body();

        assertThat(page).containsPattern("href=\"/go\"[^>]*aria-current=\"page\"|aria-current=\"page\"[^>]*href=\"/go\"");
    }

    @Test
    void aStudentIsFoundByPartOfTheNameIgnoringCaseAndYo() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        StudentId student = students.create(teacher.id(), "Пётр Иванов");
        Browser browser = loggedIn(teacher);

        for (String query : new String[] {"ива", "ПЁТР", "петр"}) {
            String page = browser.get(jump(query)).body();
            assertThat(page).as("по «%s»", query)
                    .contains("Пётр Иванов")
                    .contains("href=\"/students/" + student.value() + "\"")
                    .contains("href=\"/mastery?student=" + student.value() + "\"");
        }
    }

    @Test
    void aWithdrawnStudentIsFoundAndMarked() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        StudentId student = students.create(teacher.id(), "Сидоров Олег");
        students.setWithdrawn(teacher.id(), student, true);

        String page = loggedIn(teacher).get(jump("сидоров")).body();

        assertThat(page).contains("Сидоров Олег").contains(">выбыл<");
    }

    @Test
    void aGroupIsFoundByPartOfTheName() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        GroupId group = groups.create(teacher.id(), "9Б вечерняя");

        String page = loggedIn(teacher).get(jump("вечер")).body();

        assertThat(page).contains("9Б вечерняя").contains("href=\"/groups/" + group.value() + "\"");
    }

    @Test
    void problemsAreFoundByNumbersAndMissingOnesAreNamed() {
        ProblemId problem = library.problem(library.topic());
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);

        String page = loggedIn(teacher).get(jump(problem.value() + ", " + MISSING)).body();

        assertThat(page)
                .contains("Задача " + problem.value())
                .contains("href=\"/problems/" + problem.value() + "\"")
                .contains("href=\"/problems/" + problem.value() + "/show\"")
                .contains("Нет в библиотеке: " + MISSING);
    }

    @Test
    void wordsAreNotTakenForNumbers() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);

        String page = loggedIn(teacher).get(jump("неделя")).body();

        assertThat(page).doesNotContain("id=\"jump-problems\"").doesNotContain("Не разобрано");
    }

    @Test
    void anActionIsFoundByAWord() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);

        String page = loggedIn(teacher).get(jump("неделя")).body();

        assertThat(page).contains("Неделя расписания").contains("href=\"/schedule\"")
                .doesNotContain("Новое Занятие").doesNotContain("Выдать ДЗ");
    }

    @Test
    void anEmptyLineShowsEveryActionOfTheRoleAndNothingElse() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        students.create(teacher.id(), "Иванов Пётр");

        String page = loggedIn(teacher).get("/go").body();

        for (JumpAction action : JumpAction.values()) {
            boolean teachers = action.offeredTo(true, false);
            assertThat(page.contains(">" + action.label() + "<"))
                    .as("действие «%s» у Учителя", action.label())
                    .isEqualTo(teachers);
        }
        assertThat(page).doesNotContain("Иванов Пётр").doesNotContain("Ничего не найдено");
    }

    @Test
    void anAdministratorSeesNoStudentsAndNoCabinetActions() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        students.create(teacher.id(), "Кузнецов Иван");
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        Browser browser = loggedIn(administrator);

        String empty = browser.get("/go").body();
        String byName = browser.get(jump("кузнецов")).body();

        assertThat(empty).contains("Новая Задача").contains("Помощник")
                .doesNotContain("Неделя расписания").doesNotContain("Выдать ДЗ");
        assertThat(byName).doesNotContain("Кузнецов Иван").doesNotContain("id=\"jump-students\"")
                .contains("Ничего не найдено");
    }

    @Test
    void nothingFoundIsSaidInWords() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);

        String page = loggedIn(teacher).get(jump("щщщщ")).body();

        assertThat(page).contains("Ничего не найдено");
    }

    @Test
    void theQueryStaysInTheField() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);

        String page = loggedIn(teacher).get(jump("ива")).body();

        assertThat(page).contains("value=\"ива\"").contains("Найти");
    }

    /** Действие ведёт на существующую страницу: адрес отвечает той роли, которой предложен. */
    @Test
    void everyActionAddressAnswers() {
        Browser teacher = loggedIn(accounts.settled(Role.TEACHER));
        Browser administrator = loggedIn(accounts.settled(Role.ADMINISTRATOR));
        for (JumpAction action : JumpAction.values()) {
            Browser browser = action.offeredTo(true, false) ? teacher : administrator;
            assertThat(browser.get(action.address()).status())
                    .as("«%s» → %s", action.label(), action.address())
                    .isEqualTo(200);
        }
    }

    private static String jump(String query) {
        return "/go?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
    }

    private Browser loggedIn(TestAccounts.Account account) {
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        return browser;
    }
}
