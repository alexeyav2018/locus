package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Блок числовой прямой в Тексте Задачи (figure-number-line, ADR-0069):
 * рисунок вектором, отказ со строкой текста, пометки сомнительного.
 */
class NumberLineTest {

    /** Решение задачи 2 листа «Показательные и логарифмические неравенства». */
    private static final String TASK_2 = """
            Отметим точки на прямой:

            ```numberline
            точка -3 закрашена
            точка -2 выколота
            точка 0 выколота
            точка 1 выколота
            знаки - + - - +
            штриховка до -3
            штриховка от -2 до 0
            ```

            Ответ: $x \\in (-\\infty; -3] \\cup (-2; 0)$.
            """;

    @Test
    void lineOfTask2IsAVectorDrawingNotItsText() throws IOException {
        byte[] pdf = ProblemTextRendering.render(TASK_2);

        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDResources resources = document.getPage(0).getResources();
            assertThat(imagesIn(resources)).as("растровых картинок нет").isZero();
            assertThat(formsIn(resources)).as("рисунок и формула — формы").isGreaterThanOrEqualTo(2);
            String text = new PDFTextStripper().getText(document);
            assertThat(text).contains("Отметим точки на прямой", "Ответ");
            assertThat(text).as("строки блока не выведены текстом")
                    .doesNotContain("закрашена", "штриховка", "numberline");
        }
        Path out = Path.of("target", "figure-number-line");
        Files.createDirectories(out);
        Files.write(out.resolve("task-2.pdf"), pdf);
    }

    @Test
    void figureDrawsSomethingDark() throws IOException {
        int plain = darkPixels(ProblemTextRendering.render("Отметим точки на прямой:"));
        int drawn = darkPixels(ProblemTextRendering.render(TASK_2));
        assertThat(drawn).isGreaterThan(plain + 300);
    }

    @Test
    void blankSignLeavesItsIntervalEmpty() throws IOException {
        NumberLine dotted = NumberLine.parse(java.util.List.of("точка 0 выколота", "точка 1 закрашена", "знаки · - +"), 1);
        NumberLine underscored = NumberLine.parse(java.util.List.of("точка 0 выколота", "точка 1 закрашена", "знаки _ - +"), 1);
        assertThat(dotted.signedIntervals()).as("знаки над вторым и третьим интервалами").containsExactly(1, 2);
        assertThat(underscored.signedIntervals()).containsExactly(1, 2);

        NumberLine full = NumberLine.parse(java.util.List.of("точка 0 выколота", "точка 1 закрашена", "знаки + - +"), 1);
        assertThat(full.signedIntervals()).containsExactly(0, 1, 2);
        assertThat(darkPixels(dotted.pdf(false))).as("над пропуском не нарисовано ничего")
                .isLessThan(darkPixels(full.pdf(false)));

        assertThat(NumberLine.parse(java.util.List.of("точка 0 выколота", "знаки _ _"), 1).signedIntervals())
                .as("строка из одних пропусков допустима").isEmpty();
    }

    @Test
    void blankSignStillCountsTowardsTheNumberOfSigns() {
        assertThatThrownBy(() -> NumberLine.parse(
                java.util.List.of("точка -1 закрашена", "точка 0 выколота", "точка 1 закрашена", "знаки _ - +"), 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Строка 6:")
                .hasMessageContaining("должно быть 4");
        assertThatThrownBy(() -> NumberLine.parse(java.util.List.of("точка 0 выколота", "знаки пусто +"), 1))
                .hasMessageStartingWith("Строка 3:")
                .hasMessageContaining("«пусто»")
                .hasMessageContaining("пропуск");
    }

    /** Система с. 22 листа 7667d176.pdf: две рамки на разных ярусах, штриховка под нижней (numberline-tiers). */
    @Test
    void systemDrawsItsConditionsOnDifferentTiers() throws IOException {
        java.util.List<String> points = java.util.List.of(
                "точка \\frac{1}{8} выколота", "точка \\frac{1}{2} закрашена", "точка 1 выколота");
        java.util.List<String> system = new java.util.ArrayList<>(points);
        system.addAll(java.util.List.of(
                "рамка от \\frac{1}{8} до 1, ярус 2",
                "рамка от \\frac{1}{2} до 1 ярус 1",
                "штриховка от \\frac{1}{2} до 1"));
        NumberLine tiered = NumberLine.parse(system, 1);
        assertThat(tiered.bracketTiers()).containsExactly(2, 1);
        assertThat(NumberLine.tierRise(1)).as("нижний ярус — на верхнем краю штриховки")
                .isEqualTo(NumberLine.hatchRise());
        assertThat(NumberLine.tierRise(2)).as("второй ярус выше первого").isGreaterThan(NumberLine.tierRise(1));

        java.util.List<String> hatchedOnly = new java.util.ArrayList<>(points);
        hatchedOnly.add("штриховка от \\frac{1}{2} до 1");
        NumberLine flat = NumberLine.parse(hatchedOnly, 1);
        assertThat(tiered.height()).as("второй ярус поднимает рисунок").isGreaterThan(flat.height());
        assertThat(tiered.width()).as("ярусы ширину не меняют").isEqualTo(flat.width());
        assertThat(darkPixels(tiered.pdf(false))).as("рамки нарисованы").isGreaterThan(darkPixels(flat.pdf(false)));

        java.util.List<String> lowOnly = new java.util.ArrayList<>(hatchedOnly);
        lowOnly.add("рамка от \\frac{1}{2} до 1, ярус 1");
        assertThat(NumberLine.parse(lowOnly, 1).height()).as("ярус 1 высоту не меняет").isEqualTo(flat.height());

        byte[] pdf = ProblemTextRendering.render("С учётом ОДЗ:\n\n```numberline\n" + String.join("\n", system) + "\n```\n");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(formsIn(document.getPage(0).getResources())).as("блок с ярусами — рисунок").isPositive();
            assertThat(new PDFTextStripper().getText(document)).as("строки блока не выведены текстом")
                    .doesNotContain("рамка", "ярус");
        }
        Path out = Path.of("target", "figure-number-line");
        Files.createDirectories(out);
        Files.write(out.resolve("tiers.pdf"), pdf);
    }

    @Test
    void raysGoToTheEndsOfTheLine() throws IOException {
        NumberLine rays = NumberLine.parse(java.util.List.of(
                "точка -9 выколота", "точка 1 выколота", "луч до -9, ярус 1", "луч от 1, ярус 1"), 1);
        assertThat(rays.bracketTiers()).containsExactly(1, 1);
        NumberLine bare = NumberLine.parse(java.util.List.of("точка -9 выколота", "точка 1 выколота"), 1);
        assertThat(darkPixels(rays.pdf(false))).isGreaterThan(darkPixels(bare.pdf(false)));
        assertThat(rays.height()).isEqualTo(bare.height());
    }

    @Test
    void doubtfulBracketIsHighlightedOnlyInDraft() throws IOException {
        NumberLine doubtful = NumberLine.parse(java.util.List.of(
                "точка -3 выколота", "точка 1 выколота", "рамка от -3 до ⟦1⟧, ярус 2"), 1);
        assertThat(colouredPixels(doubtful.pdf(true))).isPositive();
        assertThat(colouredPixels(doubtful.pdf(false))).isZero();
    }

    @Test
    void labelIsAFormula() {
        NumberLine line = NumberLine.parse(java.util.List.of("точка \\log_2 3 выколота", "точка 1 закрашена"), 1);
        assertThat(line.width()).isPositive();
        assertThatThrownBy(() -> NumberLine.parse(java.util.List.of("точка \\foo выколота"), 4))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Строка 5:")
                .hasMessageContaining("\\foo");
    }

    @Test
    void pointsStandInTheOrderOfLinesNotByValue() {
        byte[] pdf = ProblemTextRendering.render("""
                ```numberline
                точка 5 закрашена
                точка 1 закрашена
                ```
                """);
        assertThat(pdf).isNotEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            опечатка в слове          | точка 2 закршена           | 5 | закрашена
            точка без вида            | точка 2                    | 5 | вид
            точка без метки           | точка выколота             | 5 | без метки
            неизвестное слово         | отрезок 1 2                | 5 | неизвестное слово
            знак не плюс и не минус   | знаки + * + +              | 5 | «*»
            знаков не хватает         | знаки + -                  | 5 | должно быть 4
            штриховка от чужой точки  | штриховка от 2 до 1        | 5 | «2»
            штриховка без границ      | штриховка                  | 5 | без границ
            штриховка справа налево   | штриховка от 1 до -3       | 5 | от правой
            повтор точки              | точка -3 выколота          | 5 | уже есть
            рамка без яруса           | рамка от -3 до 1           | 5 | нет яруса
            ярус вне границ           | рамка от -3 до 1, ярус 5   | 5 | от 1 до 4
            ярус не число             | луч от 1, ярус два         | 5 | «два»
            рамка без границы         | рамка от -3, ярус 1        | 5 | две границы
            рамка справа налево       | рамка от 1 до -3, ярус 1   | 5 | от правой
            луч с двумя границами     | луч от -3 до 1, ярус 1     | 5 | одна граница
            луч от чужой точки        | луч от 2, ярус 1           | 5 | «2»
            """)
    void unreadableLineIsRefusedNamingIt(String name, String line, int number, String reason) {
        String text = """
                Решение.

                ```numberline
                точка -3 закрашена
                %s
                точка 0 выколота
                точка 1 выколота
                ```
                """.formatted(line);
        assertThatThrownBy(() -> ProblemTextRendering.render(text))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Строка " + number + ":")
                .hasMessageContaining(reason);
    }

    @Test
    void lineNumberCountsLinesOfTextAboveTheBlockIncludingDisplayFormulas() {
        String text = """
                $$
                \\frac{1}{2}
                $$

                ```numberline
                точка 1 закршена
                ```
                """;
        assertThatThrownBy(() -> ProblemTextRendering.render(text))
                .hasMessageStartingWith("Строка 6:");
    }

    @Test
    void formulaErrorBelowTheBlockStillNamesItsLine() {
        String text = """
                ```numberline
                точка 1 закрашена
                точка 2 закрашена
                ```

                Найдите $x, если
                """;
        assertThatThrownBy(() -> ProblemTextRendering.render(text))
                .hasMessageStartingWith("Строка 6:");
    }

    @Test
    void blockWithoutPointsAndUnclosedBlockAreRefused() {
        assertThatThrownBy(() -> ProblemTextRendering.render("Текст\n\n```numberline\nзнаки +\n```\n"))
                .hasMessageStartingWith("Строка 3:")
                .hasMessageContaining("нет ни одной точки");
        assertThatThrownBy(() -> ProblemTextRendering.render("Текст\n```numberline\nточка 1 закрашена\n"))
                .hasMessageStartingWith("Строка 2:")
                .hasMessageContaining("не закрыт");
    }

    @Test
    void otherFencedBlockStaysCode() throws IOException {
        byte[] pdf = ProblemTextRendering.render("```\nточка 1 закрашена\n```\n");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document)).contains("точка 1 закрашена");
        }
    }

    @Test
    void doubtIsHighlightedOnlyInDraftRendering() throws IOException {
        String doubtful = """
                ```numberline
                точка -3 закрашена
                точка ⟦-2⟧ выколота
                знаки - + -
                ```
                Сомнение ⟦вне⟧ блока.
                """;
        String plain = DoubtMarks.strip(doubtful);

        assertThat(colouredPixels(ProblemTextRendering.render(plain))).as("Задача чёрно-белая").isZero();
        assertThat(colouredPixels(ProblemTextRendering.render(doubtful)))
                .as("Задача: пометки в блоке пропускаются, подсветки нет").isZero();
        byte[] draft = ProblemTextRendering.renderDraft(doubtful);
        assertThat(colouredPixels(draft)).as("черновик подсвечивает точку").isGreaterThan(50);
        try (PDDocument document = Loader.loadPDF(draft)) {
            assertThat(new PDFTextStripper().getText(document))
                    .as("знаки пометки вне блока сняты")
                    .contains("Сомнение вне блока")
                    .doesNotContain("⟦", "⟧");
        }
    }

    @Test
    void captionNamesTheFigureWithAWord() {
        assertThat(ProblemTextRendering.withoutFormulas("Решите $x^2 < 1$.\n```numberline\nточка 1 закрашена\n```\nОтвет"))
                .isEqualTo("Решите [формула].\n[рисунок]\nОтвет");
        assertThat(ProblemTextRendering.withoutFormulas("```numberline\nточка 1"))
                .as("незакрытый блок — как есть")
                .isEqualTo("```numberline\nточка 1");
    }

    private static int imagesIn(PDResources resources) throws IOException {
        int images = 0;
        for (COSName name : resources.getXObjectNames()) {
            PDXObject object = resources.getXObject(name);
            if (object instanceof PDImageXObject) {
                images++;
            } else if (object instanceof PDFormXObject form && form.getResources() != null) {
                images += imagesIn(form.getResources());
            }
        }
        return images;
    }

    private static int formsIn(PDResources resources) throws IOException {
        int forms = 0;
        for (COSName name : resources.getXObjectNames()) {
            if (resources.getXObject(name) instanceof PDFormXObject) {
                forms++;
            }
        }
        return forms;
    }

    private static int darkPixels(byte[] pdf) throws IOException {
        return count(pdf, false);
    }

    private static int colouredPixels(byte[] pdf) throws IOException {
        return count(pdf, true);
    }

    private static int count(byte[] pdf, boolean coloured) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            BufferedImage page = new PDFRenderer(document).renderImageWithDPI(0, 100);
            int found = 0;
            for (int y = 0; y < page.getHeight(); y++) {
                for (int x = 0; x < page.getWidth(); x++) {
                    int rgb = page.getRGB(x, y);
                    int red = (rgb >> 16) & 0xFF;
                    int green = (rgb >> 8) & 0xFF;
                    int blue = rgb & 0xFF;
                    if (coloured ? red - blue > 60 && green - blue > 40 : blue < 128) {
                        found++;
                    }
                }
            }
            return found;
        }
    }
}
