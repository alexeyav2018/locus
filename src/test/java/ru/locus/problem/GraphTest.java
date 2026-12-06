package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
 * Блок графика функции в Тексте Задачи (figure-graph, ADR-0073):
 * кривая по формуле, проекции, кусочная функция, отказ со строкой текста,
 * пометки сомнительного.
 */
class GraphTest {

    /** Показательная кривая с проекциями — сценарий спеки. */
    private static final String EXPONENT = """
            Построим график:

            ```graph
            x от -1 до 2.5
            y от -0.5 до 5
            кривая y = 2^x
            проекция x = 1, подписи x_1; y_1
            проекция x = 2, подписи x_2; y_2
            ```

            Функция возрастает.
            """;

    /** Кусочная функция (design.md, Р8). */
    private static final List<String> PIECEWISE = List.of(
            "x от 0 до 8.5",
            "y от 0 до 5.4",
            "кривая y = x^2, от 0 до 2",
            "кривая y = 4 - 2sin(pi(x-2)/2), от 2 до 4",
            "кривая y = 16/x, от 4 до 8");

    /** Блок с. 28 листа: косинус, пунктирная прямая, засечка, штриховка. */
    private static final String PAGE_28 = """
            ```graph
            t от -0.2 до 1.2
            y от -1.2 до 1.2
            кривая y = cos(2 pi t), от 0 до 1
            прямая y = 1/2, пунктиром
            засечка t = 1/6, подпись \\frac{1}{6}
            засечка t = 5/6, подпись \\frac{5}{6}
            штриховка от 0 до 1/6
            ```
            """;

    @Test
    void exponentWithProjectionsIsAVectorDrawingNotItsText() throws IOException {
        byte[] pdf = ProblemTextRendering.render(EXPONENT);

        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDResources resources = document.getPage(0).getResources();
            assertThat(imagesIn(resources)).as("растровых картинок нет").isZero();
            assertThat(formsIn(resources)).as("рисунок — форма").isPositive();
            String text = new PDFTextStripper().getText(document);
            assertThat(text).contains("Построим график", "Функция возрастает");
            assertThat(text).as("строки блока не выведены текстом")
                    .doesNotContain("кривая", "проекция", "graph");
        }
        assertThat(darkPixels(pdf)).as("рисунок что-то рисует")
                .isGreaterThan(darkPixels(ProblemTextRendering.render("Построим график:\n\nФункция возрастает.")) + 300);
        Path out = Path.of("target", "figure-graph");
        Files.createDirectories(out);
        Files.write(out.resolve("exponent.pdf"), pdf);
    }

    @Test
    void projectionEndsOnTheCurve() {
        Graph graph = Graph.parse(List.of(
                "x от -1 до 2.5", "y от -0.5 до 5", "кривая y = 2^x",
                "проекция x = 1, подписи x_1; y_1", "проекция x = 2, подписи x_2; y_2"), 1);
        List<Point2D.Double> points = graph.projectionPoints();
        assertThat(points).hasSize(2);
        assertThat(points.get(0).y).isCloseTo(2, within(1e-12));
        assertThat(points.get(1).x).isEqualTo(2);
        assertThat(points.get(1).y).as("пунктир x = 2 кончается на высоте 4").isCloseTo(4, within(1e-12));

        Point2D.Float end = graph.pixel(2, 4);
        assertThat(nearestDistance(graph.curvePixels(1), end))
                .as("конец пунктира лежит на нарисованной кривой").isLessThan(1f);
    }

    @Test
    void polylineGoesThroughItsPoints() {
        Graph graph = Graph.parse(List.of(
                "x от -4 до 3", "y от -1 до 3", "ломаная (-3; 0) (-1; 2) (2; 2)"), 1);
        List<Point2D.Float> pixels = graph.polylinePixels(1);
        assertThat(pixels).containsExactly(graph.pixel(-3, 0), graph.pixel(-1, 2), graph.pixel(2, 2));
    }

    @Test
    void piecewiseFunctionDrawsEachPieceOnItsInterval() throws IOException {
        List<String> lines = new ArrayList<>(PIECEWISE);
        lines.add("проекция x = 3");
        lines.add("проекция x = 2, подписи 2; 4");
        lines.add("проекция x = 4");
        Graph graph = Graph.parse(lines, 1);

        assertThat(graph.curveRange(1)).containsExactly(0, 2);
        assertThat(graph.curveRange(2)).containsExactly(2, 4);
        assertThat(graph.curveRange(3)).containsExactly(4, 8);
        Point2D.Float left = graph.pixel(2, 0);
        Point2D.Float right = graph.pixel(4, 0);
        for (Point2D.Float vertex : vertices(graph.curvePixels(2))) {
            assertThat(vertex.x).as("второй кусок только на [2; 4]").isBetween(left.x - 0.01f, right.x + 0.01f);
        }

        List<Point2D.Double> points = graph.projectionPoints();
        assertThat(points.get(0).y).as("x = 3 — точка второго куска на высоте 2").isCloseTo(2, within(1e-9));
        assertThat(points.get(1).y).as("стык x = 2: куски сходятся в 4").isCloseTo(4, within(1e-9));
        assertThat(points.get(2).y).as("стык x = 4: куски сходятся в 4").isCloseTo(4, within(1e-9));

        byte[] pdf = ProblemTextRendering.render("```graph\n" + String.join("\n", lines) + "\n```\n");
        Path out = Path.of("target", "figure-graph");
        Files.createDirectories(out);
        Files.write(out.resolve("piecewise.pdf"), pdf);
    }

    @Test
    void projectionAtAJumpNeedsTheCurveNamed() {
        List<String> jump = List.of(
                "x от -2 до 2", "y от -2 до 2",
                "кривая y = -1, от -2 до 0", "кривая y = 1, от 0 до 2");
        List<String> unnamed = new ArrayList<>(jump);
        unnamed.add("проекция x = 0");
        assertThatThrownBy(() -> Graph.parse(unnamed, 3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Строка 8:")
                .hasMessageContaining("назовите кривую");

        List<String> named = new ArrayList<>(jump);
        named.add("проекция x = 0, кривая 2");
        assertThat(Graph.parse(named, 3).projectionPoints().getFirst().y).isEqualTo(1);
    }

    @Test
    void page28BlockIsDrawn() throws IOException {
        byte[] pdf = ProblemTextRendering.render(PAGE_28);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(formsIn(document.getPage(0).getResources())).isPositive();
            assertThat(new PDFTextStripper().getText(document)).doesNotContain("штриховка", "засечка");
        }
        assertThat(darkPixels(pdf)).isGreaterThan(300);
        Path out = Path.of("target", "figure-graph");
        Files.createDirectories(out);
        Files.write(out.resolve("page-28.pdf"), pdf);
    }

    /** Образец из подсказки {@code figure-hint.html} отрисовывается без отказа (design.md Р6). */
    @Test
    void hintSampleIsDrawn() throws IOException {
        String sample = """
                Решите уравнение.

                ```graph
                x от -2 до 4
                y от -1 до 9
                клетки
                кривая y = 2^x
                проекция x = 1, подписи x_1; y_1
                проекция x = 3, подписи x_2; y_2
                ```""";
        assertThat(darkPixels(ProblemTextRendering.render(sample))).isGreaterThan(300);
    }

    @Test
    void curveIsNotDrawnWhereItIsUndefined() {
        Graph graph = Graph.parse(List.of("x от -3 до 3", "y от -3 до 3", "кривая y = ln(x)"), 1);
        Point2D.Float zero = graph.pixel(0, 0);
        for (Point2D.Float vertex : vertices(graph.curvePixels(1))) {
            assertThat(vertex.x).as("левее нуля ln не рисуется").isGreaterThanOrEqualTo(zero.x - 0.01f);
        }
        Graph hyperbola = Graph.parse(List.of("x от -3 до 3", "y от -3 до 3", "кривая y = 1/x"), 1);
        assertThat(hyperbola.curvePixels(1)).as("гипербола рвётся у асимптоты").hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void gridKeepsTheScaleEqual() {
        Graph graph = Graph.parse(List.of("x от -2 до 4", "y от -1 до 3", "клетки"), 1);
        Point2D.Float origin = graph.pixel(0, 0);
        Point2D.Float unitX = graph.pixel(1, 0);
        Point2D.Float unitY = graph.pixel(0, 1);
        assertThat(unitX.x - origin.x).isCloseTo(origin.y - unitY.y, within(0.01f));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            неразбираемая формула     | кривая y = 2^^x                    | 6 | формула кривой
            неизвестная функция       | кривая y = sinh(x)                 | 6 | sinh
            неизвестное слово         | парабола y = x^2                   | 6 | неизвестное слово
            кривая не от своей оси    | кривая x = y                       | 6 | кривая y = формула от x
            третья ось                | z от 0 до 1                        | 6 | третья ось
            пустой промежуток кривой  | кривая y = x, от 2 до 1            | 6 | пуст
            кривая нигде не определена | кривая y = sqrt(x - 10)           | 6 | ни в одной точке
            точка вне поля            | точка (10; 1) закрашена            | 6 | вне поля
            точка без вида            | точка (1; 1)                       | 6 | вида
            засечка вне поля          | засечка x = 7                      | 6 | вне поля
            подпись вне поля          | подпись (1; 9) A                   | 6 | вне поля
            вершина ломаной вне поля  | ломаная (0; 0) (1; 20)             | 6 | вершина ломаной
            ломаная из одной точки    | ломаная (0; 0)                     | 6 | двух точек
            прямая вне поля           | прямая y = 8                       | 6 | вне поля
            проекция вне поля         | проекция x = 9                     | 6 | вне поля
            проекция кривой, которой нет | проекция x = 1, кривая 3        | 6 | кривой 3 нет
            проекция вне области      | проекция x = -1                    | 6 | не определена
            неразбираемая метка       | точка (1; 1) закрашена, подпись \\foo | 6 | \\foo
            переменная в числе        | засечка x = 2x                     | 6 | переменной
            повтор клеток             | клетки 2                           | 7 | уже была
            лишняя часть строки       | прямая y = 1, подпись A            | 6 | нет части
            """)
    void unreadableLineIsRefusedNamingIt(String name, String line, int number, String reason) {
        String text = """
                Решение.

                ```graph
                x от -2 до 5
                y от -2 до 5
                %s
                клетки
                кривая y = ln(x)
                ```
                """.formatted(line);
        assertThatThrownBy(() -> ProblemTextRendering.render(text))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Строка " + number + ":")
                .hasMessageContaining(reason);
    }

    @Test
    void fourthLineWithBrokenFormulaIsNamed() {
        String text = "Решение.\n```graph\nx от -1 до 2\nкривая y = 2^^x\ny от 0 до 4\n```\n";
        assertThatThrownBy(() -> ProblemTextRendering.render(text))
                .hasMessageStartingWith("Строка 4:");
    }

    @Test
    void missingAxisAndUnclosedBlockAreRefused() {
        assertThatThrownBy(() -> ProblemTextRendering.render("Текст\n\n```graph\nx от 0 до 1\nкривая y = x\n```\n"))
                .hasMessageStartingWith("Строка 3:")
                .hasMessageContaining("одна ось");
        assertThatThrownBy(() -> ProblemTextRendering.render("Текст\n```graph\nx от 0 до 1\n"))
                .hasMessageStartingWith("Строка 2:")
                .hasMessageContaining("graph не закрыт");
        assertThatThrownBy(() -> ProblemTextRendering.render("```graph\nx от 1 до 1\ny от 0 до 1\n```\n"))
                .hasMessageStartingWith("Строка 2:")
                .hasMessageContaining("пуст");
    }

    @Test
    void commaInsideFormulaIsNotAPartOfTheLine() {
        Graph graph = Graph.parse(List.of(
                "x от 0.1 до 9", "y от -1 до 4", "кривая y = log(2, x), от 0.5 до 8, пунктиром",
                "проекция x = 8, подписи 8; 3"), 1);
        assertThat(graph.projectionPoints().getFirst().y).isCloseTo(3, within(1e-12));
        assertThat(graph.curveRange(1)).containsExactly(0.5, 8);
    }

    @Test
    void doubtIsHighlightedOnlyInDraftRendering() throws IOException {
        String doubtful = """
                ```graph
                x от -1 до 2.5
                y от -0.5 до 5
                кривая y = ⟦2^x⟧
                точка (0; 1) ⟦закрашена⟧
                ```
                """;
        assertThat(colouredPixels(ProblemTextRendering.render(doubtful)))
                .as("Задача: пометки в блоке пропускаются, подсветки нет").isZero();
        assertThat(colouredPixels(ProblemTextRendering.renderDraft(doubtful)))
                .as("черновик подсвечивает кривую и точку").isGreaterThan(50);
    }

    @Test
    void captionNamesTheGraphWithAWord() {
        assertThat(ProblemTextRendering.withoutFormulas("График:\n```graph\nx от 0 до 1\ny от 0 до 1\n```\nОтвет"))
                .isEqualTo("График:\n[рисунок]\nОтвет");
    }

    private static List<Point2D.Float> vertices(List<Path2D.Float> paths) {
        List<Point2D.Float> vertices = new ArrayList<>();
        float[] coords = new float[6];
        for (Path2D.Float path : paths) {
            for (PathIterator it = path.getPathIterator(null); !it.isDone(); it.next()) {
                it.currentSegment(coords);
                vertices.add(new Point2D.Float(coords[0], coords[1]));
            }
        }
        return vertices;
    }

    /** Расстояние от точки до ближайшего отрезка нарисованных участков. */
    private static float nearestDistance(List<Path2D.Float> paths, Point2D.Float point) {
        double nearest = Double.MAX_VALUE;
        float[] coords = new float[6];
        for (Path2D.Float path : paths) {
            Point2D.Float previous = null;
            for (PathIterator it = path.getPathIterator(null); !it.isDone(); it.next()) {
                int kind = it.currentSegment(coords);
                Point2D.Float current = new Point2D.Float(coords[0], coords[1]);
                if (kind == PathIterator.SEG_LINETO && previous != null) {
                    nearest = Math.min(nearest,
                            new java.awt.geom.Line2D.Float(previous, current).ptSegDist(point));
                }
                previous = current;
            }
        }
        return (float) nearest;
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
