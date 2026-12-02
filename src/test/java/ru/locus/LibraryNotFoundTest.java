package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.problem.ProblemId;
import ru.locus.problem.ProblemService;
import ru.locus.theory.TheoryMaterialId;
import ru.locus.theory.TheoryService;
import ru.locus.user.Role;

/**
 * Требования «Несуществующая Задача отвечает „не найдено“» (problem-catalog)
 * и «Несуществующий материал отвечает „не найдено“» (theory-materials):
 * устаревшая ссылка на общую библиотеку — 404 своей страницей, а не 500.
 * Отказ действия остаётся отказом с текстом (design.md library-not-found-404, Р1).
 */
class LibraryNotFoundTest extends IntegrationTest {

    private static final long MISSING = 999_999_999L;

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private ProblemService problems;

    @Autowired
    private TheoryService theory;

    @AfterEach
    void logOut() {
        LoggedIn.nobody();
    }

    /** Сценарий «Устаревшая ссылка на Задачу». */
    @Test
    void missingProblemIsNotFound() {
        assertNotFoundPage(teacher().get("/problems/" + MISSING));
    }

    /** Сценарий «Страница условия несуществующей Задачи». */
    @Test
    void conditionPageOfAMissingProblemIsNotFound() {
        assertThat(teacher().get("/problems/" + MISSING + "/condition/pages/1").status()).isEqualTo(404);
        assertThat(teacher().get("/problems/" + MISSING + "/condition").status()).isEqualTo(404);
        assertThat(teacher().get("/problems/" + MISSING + "/solution/pages/1").status()).isEqualTo(404);
    }

    /** Сценарий «Устаревшая ссылка на материал». */
    @Test
    void missingTheoryMaterialIsNotFound() {
        assertNotFoundPage(teacher().get("/theory/" + MISSING));
    }

    /**
     * Отказ действия прежний: формы и инструменты Помощника ловят
     * {@link IllegalArgumentException} с текстом, и «не существует» ею остаётся.
     */
    @Test
    void actionOnAMissingObjectIsStillARefusalWithText() {
        LoggedIn.as(Role.ADMINISTRATOR);

        assertThatThrownBy(() -> problems.edit(new ProblemId(MISSING), null, List.of(), List.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("не существует");
        assertThatThrownBy(() -> theory.delete(new TheoryMaterialId(MISSING)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("не существует");
    }

    private static void assertNotFoundPage(Browser.Page page) {
        assertThat(page.status()).isEqualTo(404);
        assertThat(page.body())
                .contains("Страница не найдена")
                .doesNotContain("Exception");
    }

    private Browser teacher() {
        TestAccounts.Account account = accounts.settled(Role.TEACHER);
        Browser browser = new Browser(port);
        browser.logIn(account.login(), account.password());
        return browser;
    }
}
