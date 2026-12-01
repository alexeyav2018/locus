package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
import ru.locus.file.FileType;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.Role;

/**
 * Показ условия ученику (design.md tablet-shell, Р6): только страницы
 * условия и «Закрыть», обеим ролям, без фильтра по владельцу.
 *
 * Сравнивается видимое и отдельные адреса, а не разметка целиком
 * (antipatterns.md, «Сравнение разметки страницы целиком»).
 */
class ProblemShowScreenTest extends IntegrationTest {

    private static final Pattern BUTTON_OR_LINK = Pattern.compile("<(a|button)[\\s>]");

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private ProblemService problems;

    private ProblemId problem;

    @BeforeEach
    void setTheScene() {
        LoggedIn.as(Role.ADMINISTRATOR);
        TaxonomyNodeId topic = library.topic();
        problem = problems.create(ExamPart.SECOND,
                List.of(topic), List.of(library.method()), List.of(),
                new UploadedFile(TestLibrary.renderablePdf(2), FileType.PDF),
                new UploadedFile(TestLibrary.renderablePdf(1), FileType.PDF));
    }

    @AfterEach
    void logOut() {
        LoggedIn.nobody();
    }

    /** Сценарий «Учитель показывает условие»: обе страницы условия с номерами. */
    @Test
    void bothRolesSeeTheConditionPagesNumbered() {
        for (Role role : List.of(Role.TEACHER, Role.ADMINISTRATOR)) {
            Browser.Page show = as(role).get(address());

            assertThat(show.status()).as(role.name()).isEqualTo(200);
            assertThat(show.body())
                    .as("картинки показа — свои, обрезанные, двойной плотности (show-trim-fit, Р1, Р3)")
                    .contains("srcset=\"/problems/" + problem.value() + "/show/pages/1 2x\"")
                    .contains("srcset=\"/problems/" + problem.value() + "/show/pages/2 2x\"")
                    .doesNotContain("/condition/pages/")
                    .contains("1 / 2")
                    .contains("2 / 2");
        }
    }

    /** Картинка показа — JPEG обеим ролям; страницы вне файла нет — 404. */
    @Test
    void theShownPageIsAnImageForBothRoles() {
        for (Role role : List.of(Role.TEACHER, Role.ADMINISTRATOR)) {
            Browser.Page page = as(role).get(address() + "/pages/1");

            assertThat(page.status()).as(role.name()).isEqualTo(200);
            assertThat(page.contentType()).as(role.name()).startsWith("image/jpeg");
        }
        assertThat(as(Role.TEACHER).get(address() + "/pages/3").status()).isEqualTo(404);
        assertThat(as(Role.TEACHER).get("/problems/999999999/show/pages/1").status()).isEqualTo(404);
    }

    /** Сценарий «Лишнего на экране нет». */
    @Test
    void nothingButTheConditionAndClose() {
        String body = as(Role.TEACHER).get(address()).body();

        assertThat(body)
                .as("ни решения, ни шапки, ни полосы разделов")
                .doesNotContain("/solution")
                .doesNotContain("class=\"topbar\"")
                .doesNotContain("class=\"rail")
                .doesNotContain("Выйти")
                .doesNotContain("<form");
        assertThat(BUTTON_OR_LINK.matcher(body).results().count())
                .as("единственное действие — «Закрыть»")
                .isEqualTo(1);
        assertThat(body).contains(">Закрыть</a>");
    }

    /** «Закрыть» ведёт по from, без него — на страницу Задачи. */
    @Test
    void closeGoesBackByFromOrToTheProblem() {
        Browser teacher = as(Role.TEACHER);

        assertThat(teacher.get(address() + "?from=/assignments").body())
                .contains("href=\"/assignments\"");
        assertThat(teacher.get(address()).body())
                .contains("href=\"/problems/" + problem.value() + "\"");
    }

    @Test
    void problemPageOffersTheShow() {
        assertThat(as(Role.TEACHER).get("/problems/" + problem.value()).body())
                .contains("Показать ученику")
                .contains("/problems/" + problem.value() + "/show");
    }

    @Test
    void aMissingProblemIsNotFound() {
        assertThat(as(Role.TEACHER).get("/problems/999999999/show").status()).isEqualTo(404);
    }

    private String address() {
        return "/problems/" + problem.value() + "/show";
    }

    private Browser as(Role role) {
        TestAccounts.Account account = accounts.settled(role);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        return browser;
    }
}
