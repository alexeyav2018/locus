package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Признак готовности tablet-rest (design.md, Р1): прежней шапкой
 * {@code shell :: header} рисуются только страницы, которые открывает
 * лишь Администратор. Каждая страница, которую открывает Учитель,
 * стоит на каркасе рабочего места ({@code shell :: rail}).
 *
 * Список ниже поимённый: новый шаблон на шапке без записи здесь валит
 * тест — либо он на полосе, либо его автор явно решил, что Учитель
 * его не открывает.
 */
class TeacherPagesOnWorkspaceTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** Шаблоны, которые открывает только Администратор. */
    private static final Set<String> ADMINISTRATOR_ONLY = Set.of(
            "problem/form.html",
            "problem/intake.html",
            "problem/intake-list.html",
            "theory/form.html",
            "user/list.html");

    @Test
    void onlyAdministratorPagesKeepTheHeader() throws IOException {
        List<String> onHeader;
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            onHeader = files.filter(path -> path.toString().endsWith(".html"))
                    .filter(path -> !path.endsWith("fragments/shell.html"))
                    .filter(path -> read(path).contains("fragments/shell :: header"))
                    .map(path -> TEMPLATES.relativize(path).toString().replace('\\', '/'))
                    .toList();
        }

        assertThat(onHeader)
                .as("шаблоны на прежней шапке вне списка страниц Администратора: "
                        + "перенесите на shell :: rail или впишите в ADMINISTRATOR_ONLY")
                .allMatch(ADMINISTRATOR_ONLY::contains);
    }

    @Test
    void theAdministratorListNamesOnlyExistingHeaderPages() {
        assertThat(ADMINISTRATOR_ONLY)
                .as("запись списка без шаблона на шапке — устаревшая, уберите её")
                .allMatch(name -> Files.exists(TEMPLATES.resolve(name))
                        && read(TEMPLATES.resolve(name)).contains("fragments/shell :: header"));
    }

    @Test
    void theTeacherPagesOfThisChangeAreOnTheRail() {
        for (String page : List.of("home.html", "taxonomy/tree.html", "problem/problem.html",
                "theory/material.html", "file/viewer.html", "dictionary/dictionaries.html",
                "assistant/page.html", "assignment/batch.html", "error.html", "user/password.html")) {
            assertThat(read(TEMPLATES.resolve(page))).as(page).contains("fragments/shell :: rail");
        }
    }

    private static String read(Path page) {
        try {
            return Files.readString(page);
        } catch (IOException e) {
            throw new IllegalStateException(page.toString(), e);
        }
    }
}
