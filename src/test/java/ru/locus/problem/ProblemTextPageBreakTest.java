package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.geom.Point2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.Test;

/**
 * Выключная формула и рисунок не режутся границей страниц
 * (formula-page-break): не помещается на остаток страницы — уходит
 * на следующую целиком.
 *
 * <p>Где именно пройдёт граница, зависит от метрик шрифта, поэтому тест
 * не подгоняет один текст под разрыв, а перебирает число строк перед
 * блоком: при каком-то из них блок без правила попадает на границу.
 * Разрезанный блок движок рисует на обеих страницах, и на каждой он
 * выходит за поле — это и ловит проверка.
 */
class ProblemTextPageBreakTest {

    /** Поле страницы из problem-text.css: 20 мм, в пунктах. */
    private static final float MARGIN_PT = 20f / 25.4f * 72f;
    private static final float TOLERANCE_PT = 1f;

    /** Строк текста на странице около сорока: перебор заведомо проходит через границу. */
    private static final int FIRST_FILLER = 15;
    private static final int LAST_FILLER = 45;

    private static final String TALL_FORMULA = """
            $$\\begin{array}{l}
            \\dfrac{x^2 - 5x + 4}{x - 3} \\geq 0 \\\\
            \\dfrac{(x - 1)(x - 4)}{x - 3} \\geq 0 \\\\
            \\dfrac{\\sqrt{25 - 16}}{2} = \\dfrac{3}{2}
            \\end{array}$$""";

    private static final String NUMBER_LINE = """
            ```numberline
            точка -3 закрашена
            точка -2 выколота
            точка 0 выколота
            знаки - + - +
            штриховка до -3
            штриховка от -2 до 0
            ```""";

    @Test
    void displayFormulaIsNeverCutByThePageBoundary() throws IOException {
        assertBlockIsNeverCut(TALL_FORMULA);
    }

    /** Цепочка преобразований пишется строка под строкой: формула стоит внутри абзаца, между строками текста. */
    @Test
    void displayFormulaInsideAParagraphIsNeverCutByThePageBoundary() throws IOException {
        assertBlockIsNeverCut("Преобразуем левую часть:\n" + TALL_FORMULA + "\nоткуда следует ответ.");
    }

    @Test
    void numberLineIsNeverCutByThePageBoundary() throws IOException {
        assertBlockIsNeverCut(NUMBER_LINE);
    }

    /** Формула выше страницы целиком не поместится нигде: отрисовка обязана завершиться, а не зациклиться. */
    @Test
    void formulaTallerThanThePageStillRenders() throws IOException {
        StringBuilder rows = new StringBuilder("$$\\begin{array}{l}\n");
        for (int row = 0; row < 40; row++) {
            rows.append("\\dfrac{x^2 - ").append(row).append("}{x - 3} \\geq 0 \\\\\n");
        }
        rows.append("x = 1\n\\end{array}$$");

        byte[] pdf = ProblemTextRendering.render("Преобразуем.\n\n" + rows + "\n\nОтвет: 1.");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isBetween(2, 4);
        }
    }

    private static void assertBlockIsNeverCut(String block) throws IOException {
        boolean reachedSecondPage = false;
        boolean stayedOnFirstPage = false;
        for (int filler = FIRST_FILLER; filler <= LAST_FILLER; filler++) {
            String text = "Строка решения.\n\n".repeat(filler) + block + "\n\nОтвет: 1.";

            try (PDDocument document = Loader.loadPDF(ProblemTextRendering.render(text))) {
                int blocks = 0;
                for (int index = 0; index < document.getNumberOfPages(); index++) {
                    PDPage page = document.getPage(index);
                    float pageHeight = page.getMediaBox().getHeight();
                    for (float[] form : formSpans(page)) {
                        blocks++;
                        assertThat(form[0]).as("низ блока, строк перед ним %d, страница %d", filler, index + 1)
                                .isGreaterThanOrEqualTo(MARGIN_PT - TOLERANCE_PT);
                        assertThat(form[1]).as("верх блока, строк перед ним %d, страница %d", filler, index + 1)
                                .isLessThanOrEqualTo(pageHeight - MARGIN_PT + TOLERANCE_PT);
                        if (index == 0) {
                            stayedOnFirstPage = true;
                        } else {
                            reachedSecondPage = true;
                        }
                    }
                }
                assertThat(blocks).as("блок нарисован один раз, строк перед ним %d", filler).isEqualTo(1);
            }
        }
        assertThat(stayedOnFirstPage).as("перебор начинается с блока на первой странице").isTrue();
        assertThat(reachedSecondPage).as("перебор проходит через границу страниц").isTrue();
    }

    /** Нижний и верхний края размещённых на странице форм, в координатах страницы. */
    private static List<float[]> formSpans(PDPage page) throws IOException {
        List<float[]> spans = new ArrayList<>();
        PDFStreamEngine engine = new PDFStreamEngine() {
            {
                addOperator(new Save(this));
                addOperator(new Restore(this));
                addOperator(new Concatenate(this));
                addOperator(new DrawObject(this));
            }

            @Override
            public void showForm(PDFormXObject form) {
                Matrix placement = form.getMatrix().multiply(getGraphicsState().getCurrentTransformationMatrix());
                Point2D.Float lower = placement.transformPoint(form.getBBox().getLowerLeftX(),
                        form.getBBox().getLowerLeftY());
                Point2D.Float upper = placement.transformPoint(form.getBBox().getUpperRightX(),
                        form.getBBox().getUpperRightY());
                spans.add(new float[] {Math.min(lower.y, upper.y), Math.max(lower.y, upper.y)});
            }
        };
        engine.processPage(page);
        return spans;
    }
}
