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
 * Граница общего и личного в строке перехода (command-palette, признак
 * готовности): чужой Ученик и чужая Группа строкой не находятся ни по
 * какому набору, а Задачи библиотеки находятся у обоих Учителей
 * одинаково — фильтр личного не просочился в общее.
 *
 * Проверка — через настоящий вход глазами двух Учителей: обе ошибки
 * границы тихие, их видно только сравнением.
 */
class JumpIsFilteredByOwnerTest extends IntegrationTest {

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
    void anotherTeachersStudentIsNotFound() {
        TestAccounts.Account owner = accounts.settled(Role.TEACHER);
        TestAccounts.Account other = accounts.settled(Role.TEACHER);
        StudentId student = students.create(owner.id(), "Сидоров Олег");
        StudentId withdrawn = students.create(owner.id(), "Сидорова Анна");
        students.setWithdrawn(owner.id(), withdrawn, true);

        String page = loggedIn(other).get(jump("сидоров")).body();

        assertThat(page)
                .as("ни действующий, ни выбывший чужой Ученик не найден")
                .doesNotContain("Сидоров Олег")
                .doesNotContain("Сидорова Анна")
                .doesNotContain("/students/" + student.value() + "\"")
                .doesNotContain("/students/" + withdrawn.value() + "\"")
                .contains("Ничего не найдено");
        assertThat(loggedIn(owner).get(jump("сидоров")).body())
                .as("своему владельцу оба находятся")
                .contains("Сидоров Олег")
                .contains("Сидорова Анна");
    }

    @Test
    void anotherTeachersGroupIsNotFound() {
        TestAccounts.Account owner = accounts.settled(Role.TEACHER);
        TestAccounts.Account other = accounts.settled(Role.TEACHER);
        GroupId group = groups.create(owner.id(), "11В олимпиадная");

        String page = loggedIn(other).get(jump("олимп")).body();

        assertThat(page)
                .doesNotContain("11В олимпиадная")
                .doesNotContain("/groups/" + group.value() + "\"");
        assertThat(loggedIn(owner).get(jump("олимп")).body()).contains("11В олимпиадная");
    }

    @Test
    void theLibraryIsFoundByBothTeachersAlike() {
        ProblemId problem = library.problem(library.topic());
        TestAccounts.Account one = accounts.settled(Role.TEACHER);
        TestAccounts.Account another = accounts.settled(Role.TEACHER);

        for (TestAccounts.Account teacher : new TestAccounts.Account[] {one, another}) {
            assertThat(loggedIn(teacher).get(jump(String.valueOf(problem.value()))).body())
                    .contains("href=\"/problems/" + problem.value() + "\"")
                    .doesNotContain("Нет в библиотеке");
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
