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
 * Требование «Принадлежность экрана видна цветом заголовка»
 * (interface-navigation, изменение {@code scope-color-heading}). Значка
 * «Общая библиотека» / «Мой кабинет» нет ни в одном шаблоне, а класс области
 * основной области {@code <main>} каждый шаблон берёт у каркаса одним
 * выражением, а не выбирает руками (design.md, Р2).
 */
class ScreenAreaTemplatesTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** Выражение области на {@code <main>}: значение даёт {@code ShellAdvice}. */
    private static final String AREA = "th:classappend=\"${shell?.areaClass()}\"";

    /**
     * Шаблоны с {@code <main>} без области: форма входа и показ условия ученику
     * без шапки, страница ошибки и смена пароля — экраны без области
     * (design.md, Р1), их {@code <main>} уже несёт свой {@code th:classappend}.
     */
    private static final Set<String> WITHOUT_AREA = Set.of(
            "login.html", "problem/show.html", "error.html", "user/password.html", "fragments/shell.html");

    @Test
    void noTemplateCarriesTheScopeBadge() throws IOException {
        assertThat(templates().filter(path -> read(path).matches("(?s).*class=\"scope\\b.*")))
                .as("шаблоны со значком scope: принадлежность показывает цвет заголовка")
                .isEmpty();
    }

    @Test
    void everyScreenTakesItsAreaFromTheShell() throws IOException {
        List<String> missing = templates()
                .filter(path -> read(path).contains("<main id=\"main\""))
                .map(path -> TEMPLATES.relativize(path).toString())
                .filter(name -> !WITHOUT_AREA.contains(name))
                .filter(name -> !read(TEMPLATES.resolve(name)).matches("(?s).*<main id=\"main\"[^>]*" + java.util.regex.Pattern.quote(AREA) + ".*"))
                .toList();

        assertThat(missing).as("<main> без области экрана из каркаса").isEmpty();
    }

    @Test
    void searchDoesNotTalkAboutTheAddress() {
        assertThat(read(TEMPLATES.resolve("problem/search.html"))).doesNotContain("в адресе страницы");
    }

    private static Stream<Path> templates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            return files.filter(path -> path.toString().endsWith(".html")).toList().stream();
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
