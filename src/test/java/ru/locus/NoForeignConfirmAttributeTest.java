package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Требование «Необратимое действие спрашивает подтверждение один раз»
 * (interface-navigation, изменение {@code double-confirm}). Вопрос задаёт
 * {@code locus.js} по атрибуту {@code data-locus-confirm}. Атрибуты
 * {@code data-confirm} и {@code up-confirm} Unpoly читает как свои и после
 * согласия спрашивает ещё раз — у формы {@code up-submit} вопросов стало бы два.
 */
class NoForeignConfirmAttributeTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    @Test
    void templatesConfirmOnlyThroughLocusAttribute() throws IOException {
        List<Path> offending;
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            offending = files.filter(path -> path.toString().endsWith(".html"))
                    .filter(NoForeignConfirmAttributeTest::usesForeignAttribute)
                    .toList();
        }

        assertThat(offending)
                .as("шаблоны с data-confirm или up-confirm: Unpoly задаст второй вопрос, пишите data-locus-confirm")
                .isEmpty();
    }

    @Test
    void locusAttributeIsInUse() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            assertThat(files.filter(path -> path.toString().endsWith(".html"))
                    .filter(path -> read(path).contains("data-locus-confirm=")))
                    .as("формы с подтверждением есть")
                    .hasSizeGreaterThan(5);
        }
    }

    private static boolean usesForeignAttribute(Path page) {
        String text = read(page);
        return text.contains("data-confirm=") || text.contains("up-confirm=");
    }

    private static String read(Path page) {
        try {
            return Files.readString(page);
        } catch (IOException e) {
            throw new IllegalStateException(page.toString(), e);
        }
    }
}
