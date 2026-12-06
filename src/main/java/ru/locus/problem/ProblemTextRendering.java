package ru.locus.problem;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.outputdevice.helper.ExternalResourceControlPriority;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.util.XRLog;
import de.rototor.pdfbox.graphics2d.PdfBoxGraphics2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.commonmark.node.Image;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.HtmlWriter;
import org.scilab.forge.jlatexmath.JMathTeXException;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;

/**
 * Отрисовка Текста Задачи в PDF — чистая функция «Markdown с формулами
 * LaTeX → PDF» внутри приложения (ADR-0055, ADR-0058).
 *
 * <p>Страницу вёрстает openhtmltopdf поверх того же PDFBox, что у сборки:
 * абзацы, списки и переносы делает движок CSS, а не этот класс. Формулу
 * рисует JLaTeXMath через Graphics2D в отдельный маленький PDF — вектором,
 * а не картинкой, глифы контурами, — и движок вставляет этот PDF в строку
 * как встроенный документ {@code data:application/pdf}. Не элементом
 * {@code <object>} с собственной отрисовкой: такой элемент openhtmltopdf
 * в строке рисует не на своём месте, а встроенный PDF ставит по границам
 * его блока, как картинку.
 *
 * <p><b>Формулы вынимаются до Markdown.</b> Обратная косая в Markdown —
 * экранирование: прошедшая через CommonMark формула {@code \{x\}} стала бы
 * {@code {x}}, а {@code \\} — одной косой, и PDF разошёлся бы с текстом
 * молча. Поэтому сначала текст проходит сканер: {@code $$…$$} — выключная
 * формула, {@code $…$} — строчная, {@code \$} — знак доллара; формула
 * заменяется меткой, которую Markdown не трогает, а после перевода
 * в разметку метка становится элементом формулы. Это разбор записи,
 * а не содержимого: что написано в задаче, Локус не понимает (ADR-0055, п. 4).
 *
 * <p><b>Наружу отрисовка не ходит.</b> Текст пишет человек или модель,
 * и картинка или таблица стилей по адресу из него превратила бы сохранение
 * в запрос сервера куда угодно. Картинки Markdown выводятся подписью, сырой
 * HTML — текстом, а движку запрещена загрузка любых внешних ресурсов;
 * шрифт берётся из ресурсов приложения.
 *
 * <p><b>Рисунки вынимаются раньше формул.</b> Огороженный блок
 * {@code ```numberline} (ADR-0069) разбирается {@link NumberLine} по строкам
 * исходного текста — так отказ называет строку, которую правит учитель, —
 * и заменяется меткой рисунка отдельным абзацем, с сохранением числа строк.
 * Метка становится встроенным PDF рисунка, как выключная формула.
 *
 * <p>Одиночный перевод строки — перевод строки, как в Obsidian, где учитель
 * правит текст: цепочка преобразований пишется строка под строкой,
 * и склеивать её в абзац было бы неожиданно.
 */
public final class ProblemTextRendering {

    /** Кегль текста в пикселях CSS: 12 pt. Формулы рисуются тем же кеглем. */
    private static final float TEXT_SIZE_PX = 16f;

    private static final String FONT_FAMILY = "PT Serif";
    private static final String FONT_DIRECTORY = "/fonts/pt-serif/";
    private static final String STYLESHEET = "problem-text.css";

    /** Метка формулы — символы личного пользования Юникода: Markdown их не трогает. */
    private static final char MARK_OPEN = '\uE000';
    private static final char MARK_CLOSE = '\uE001';
    private static final Pattern MARK = Pattern.compile(MARK_OPEN + "(\\d+)" + MARK_CLOSE);
    /** Метка рисунка — тоже символы личного пользования, свои. */
    private static final char FIGURE_OPEN = '\uE002';
    private static final char FIGURE_CLOSE = '\uE003';
    private static final Pattern FIGURE = Pattern.compile(FIGURE_OPEN + "(\\d+)" + FIGURE_CLOSE);
    /** Ограды блока рисунка: до трёх пробелов отступа, как у CommonMark. */
    private static final Pattern FIGURE_FENCE = Pattern.compile(
            "^ {0,3}```\\s*(" + NumberLine.LANGUAGE + "|" + Graph.LANGUAGE + ")\\s*$");
    private static final Pattern CLOSING_FENCE = Pattern.compile("^ {0,3}```\\s*$");
    /** Чем рисунок заменяется в подписи без отрисовки. */
    private static final String FIGURE_WORD = "[рисунок]";
    /** Чем формула заменяется в подписи без отрисовки. */
    private static final String FORMULA_WORD = "[формула]";

    /** Перевод строки вплотную к выключной формуле дал бы пустую строку над ней или под ней. */
    private static final String BREAK = "<br />";

    private static final Parser MARKDOWN = Parser.builder().build();
    private static final HtmlRenderer HTML = HtmlRenderer.builder()
            .escapeHtml(true)
            .sanitizeUrls(true)
            .softbreak(BREAK + "\n")
            .nodeRendererFactory(context -> new ImageAsCaption(context.getWriter()))
            .build();

    /*
     * Движок пишет в stderr своим журналом по четыре строки INFO на каждую
     * отрисовку; предупреждения о настоящих неполадках оставлены.
     */
    static {
        for (String logger : XRLog.listRegisteredLoggers()) {
            XRLog.setLevel(logger, Level.WARNING);
        }
    }

    private ProblemTextRendering() {
    }

    /**
     * Отрисовывает текст в PDF.
     *
     * @throws IllegalArgumentException формула не разбирается JLaTeXMath
     *         или знак {@code $} открывает формулу и не закрывает её; текст
     *         отказа называет формулу или строку
     */
    public static byte[] render(String markdown) {
        return render(markdown, false);
    }

    /**
     * Отрисовка текста Черновика Задачи (figure-number-line, design.md, Р4):
     * пометки {@code ⟦…⟧} вне блоков рисунков снимаются, а помеченный
     * элемент рисунка получает подложку. Для Задачи — только {@link #render}.
     *
     * @throws IllegalArgumentException как у {@link #render}
     */
    public static byte[] renderDraft(String markdown) {
        return render(markdown, true);
    }

    private static byte[] render(String markdown, boolean draft) {
        List<String> figures = new ArrayList<>();
        String withoutFigures = markFigures(markdown, figures, draft);
        List<Formula> formulas = new ArrayList<>();
        String marked = markFormulas(withoutFigures, formulas);
        String body = withFigures(withFormulas(HTML.render(MARKDOWN.parse(marked)), formulas), figures);
        return pdf(document(body));
    }

    /**
     * Блоки {@code ```numberline} и {@code ```graph} — меткой рисунка отдельным абзацем.
     * Блок из k строк заменяется k строками (пустая, метка, пустые), чтобы
     * номера строк ниже не сдвинулись для отказов сканера формул.
     * У черновика вне блоков снимаются знаки пометки.
     */
    private static String markFigures(String text, List<String> figures, boolean draft) {
        List<String> lines = text.lines().toList();
        StringBuilder marked = new StringBuilder(text.length());
        int at = 0;
        while (at < lines.size()) {
            String line = lines.get(at);
            Matcher fence = FIGURE_FENCE.matcher(line);
            if (!fence.matches()) {
                marked.append(draft ? DoubtMarks.strip(line) : line).append('\n');
                at++;
                continue;
            }
            String language = fence.group(1);
            int close = closingFence(lines, at);
            if (close < 0) {
                throw new IllegalArgumentException("Строка " + (at + 1)
                        + ": блок " + language + " не закрыт строкой ```");
            }
            List<String> body = lines.subList(at + 1, close);
            Figure figure = language.equals(Graph.LANGUAGE)
                    ? Graph.parse(body, at + 1)
                    : NumberLine.parse(body, at + 1);
            figures.add(figureElement(figure, draft));
            marked.append('\n').append(FIGURE_OPEN).append(figures.size() - 1).append(FIGURE_CLOSE).append('\n');
            marked.append("\n".repeat(close - at - 1));
            at = close + 1;
        }
        return marked.toString();
    }

    private static String figureElement(Figure figure, boolean draft) {
        return "<img alt=\"\" class=\"figure\" src=\"data:application/pdf;base64,"
                + Base64.getEncoder().encodeToString(figure.pdf(draft)) + "\""
                + " style=\"width: " + figure.width() + "px; height: " + figure.height() + "px;\" />";
    }

    private static String withFigures(String html, List<String> figures) {
        Matcher marks = FIGURE.matcher(html);
        StringBuilder result = new StringBuilder(html.length());
        while (marks.find()) {
            marks.appendReplacement(result, Matcher.quoteReplacement(figures.get(Integer.parseInt(marks.group(1)))));
        }
        marks.appendTail(result);
        return result.toString();
    }

    /** Блоки рисунков — словом {@code [рисунок]}, без разбора; незакрытый блок остаётся как есть. */
    private static String figuresAsWord(String text) {
        List<String> lines = text.lines().toList();
        List<String> plain = new ArrayList<>();
        int at = 0;
        while (at < lines.size()) {
            int close = FIGURE_FENCE.matcher(lines.get(at)).matches() ? closingFence(lines, at) : -1;
            if (close < 0) {
                plain.add(lines.get(at));
                at++;
            } else {
                plain.add(FIGURE_WORD);
                at = close + 1;
            }
        }
        return String.join("\n", plain);
    }

    /** Строка закрывающей ограды блока, открытого строкой {@code fence}; не закрыт — {@code -1}. */
    private static int closingFence(List<String> lines, int fence) {
        for (int at = fence + 1; at < lines.size(); at++) {
            if (CLOSING_FENCE.matcher(lines.get(at)).matches()) {
                return at;
            }
        }
        return -1;
    }

    /**
     * Сканер формул. Обратная косая вне формулы и внутри неё забирает
     * следующий знак целиком — так {@code \$} остаётся знаком доллара
     * и для Markdown, и для LaTeX. Код в обратных кавычках пропускается:
     * доллар в нём — не формула.
     */
    private static String markFormulas(String text, List<Formula> formulas) {
        StringBuilder marked = new StringBuilder(text.length());
        int at = 0;
        while (at < text.length()) {
            char current = text.charAt(at);
            if (current == '\\' && at + 1 < text.length()) {
                marked.append(current).append(text.charAt(at + 1));
                at += 2;
            } else if (current == '`') {
                int end = codeSpanEnd(text, at);
                marked.append(text, at, end);
                at = end;
            } else if (current == '$') {
                boolean display = at + 1 < text.length() && text.charAt(at + 1) == '$';
                int start = at + (display ? 2 : 1);
                int close = closingDollar(text, start, display);
                if (close < 0) {
                    throw new IllegalArgumentException("Строка " + lineOf(text, at)
                            + ": знак $ открывает формулу и не закрывает её; знак доллара в тексте пишется \\$");
                }
                formulas.add(Formula.of(text.substring(start, close), display));
                marked.append(MARK_OPEN).append(formulas.size() - 1).append(MARK_CLOSE);
                at = close + (display ? 2 : 1);
            } else {
                marked.append(current);
                at++;
            }
        }
        return marked.toString();
    }

    /**
     * Текст для подписи, где формулы не рисуются (строка списка черновиков,
     * intake-tabs, design.md, Р8): тот же сканер записи, но формула
     * становится словом {@code [формула]}, а {@code \$} — знаком доллара.
     * Незакрытый {@code $} отказа не даёт — дальше текст как есть: это
     * подпись, а не отрисовка.
     */
    static String withoutFormulas(String figured) {
        String text = figuresAsWord(figured);
        StringBuilder plain = new StringBuilder(text.length());
        int at = 0;
        while (at < text.length()) {
            char current = text.charAt(at);
            if (current == '\\' && at + 1 < text.length()) {
                char next = text.charAt(at + 1);
                if (next == '$') {
                    plain.append(next);
                } else {
                    plain.append(current).append(next);
                }
                at += 2;
            } else if (current == '`') {
                int end = codeSpanEnd(text, at);
                plain.append(text, at, end);
                at = end;
            } else if (current == '$') {
                boolean display = at + 1 < text.length() && text.charAt(at + 1) == '$';
                int close = closingDollar(text, at + (display ? 2 : 1), display);
                if (close < 0) {
                    plain.append(text, at, text.length());
                    break;
                }
                plain.append(FORMULA_WORD);
                at = close + (display ? 2 : 1);
            } else {
                plain.append(current);
                at++;
            }
        }
        return plain.toString();
    }

    /** Конец кода в обратных кавычках: за такой же серией кавычек; не закрыт — серия просто текст. */
    private static int codeSpanEnd(String text, int start) {
        int run = start;
        while (run < text.length() && text.charAt(run) == '`') {
            run++;
        }
        String fence = text.substring(start, run);
        int close = text.indexOf(fence, run);
        return close < 0 ? run : close + fence.length();
    }

    private static int closingDollar(String text, int from, boolean display) {
        int at = from;
        while (at < text.length()) {
            char current = text.charAt(at);
            if (current == '\\') {
                at += 2;
            } else if (current == '$') {
                if (!display) {
                    return at;
                }
                if (at + 1 < text.length() && text.charAt(at + 1) == '$') {
                    return at;
                }
                at++;
            } else {
                at++;
            }
        }
        return -1;
    }

    private static int lineOf(String text, int position) {
        int line = 1;
        for (int at = 0; at < position; at++) {
            if (text.charAt(at) == '\n') {
                line++;
            }
        }
        return line;
    }

    /** Метки формул — элементами формулы с размерами её рисунка. */
    private static String withFormulas(String html, List<Formula> formulas) {
        String tidy = html;
        for (int index = 0; index < formulas.size(); index++) {
            if (formulas.get(index).display()) {
                String mark = MARK_OPEN + String.valueOf(index) + MARK_CLOSE;
                tidy = tidy.replace(BREAK + "\n" + mark, mark).replace(mark + BREAK + "\n", mark);
            }
        }
        Matcher marks = MARK.matcher(tidy);
        StringBuilder result = new StringBuilder(tidy.length());
        while (marks.find()) {
            int index = Integer.parseInt(marks.group(1));
            marks.appendReplacement(result, Matcher.quoteReplacement(formulas.get(index).element()));
        }
        marks.appendTail(result);
        return result.toString();
    }

    private static String document(String body) {
        return "<html><head><style>" + stylesheet() + "</style></head><body>" + body + "</body></html>";
    }

    private static byte[] pdf(String document) {
        PdfRendererBuilder builder = new PdfRendererBuilder()
                .useFastMode()
                .withHtmlContent(document, null)
                .useExternalResourceAccessControl((uri, type) -> false,
                        ExternalResourceControlPriority.RUN_BEFORE_RESOLVING_URI)
                .useExternalResourceAccessControl((uri, type) -> false,
                        ExternalResourceControlPriority.RUN_AFTER_RESOLVING_URI);
        font(builder, "PT_Serif-Web-Regular.ttf", 400, FontStyle.NORMAL);
        font(builder, "PT_Serif-Web-Bold.ttf", 700, FontStyle.NORMAL);
        font(builder, "PT_Serif-Web-Italic.ttf", 400, FontStyle.ITALIC);
        font(builder, "PT_Serif-Web-BoldItalic.ttf", 700, FontStyle.ITALIC);

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        try {
            builder.toStream(pdf).run();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return pdf.toByteArray();
    }

    private static void font(PdfRendererBuilder builder, String file, int weight, FontStyle style) {
        builder.useFont(() -> resource(FONT_DIRECTORY + file), FONT_FAMILY, weight, style, true);
    }

    private static String stylesheet() {
        try (InputStream css = ProblemTextRendering.class.getResourceAsStream(STYLESHEET)) {
            return new String(css.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static InputStream resource(String path) {
        InputStream stream = ProblemTextRendering.class.getResourceAsStream(path);
        if (stream == null) {
            throw new IllegalStateException("Нет ресурса " + path);
        }
        return stream;
    }

    /**
     * Формула и её рисунок. Рисунок строится сразу при сканировании:
     * неразбираемая формула отказывает до вёрстки, называя себя.
     */
    private record Formula(String latex, boolean display, TeXIcon icon) {

        static Formula of(String latex, boolean display) {
            try {
                TeXIcon icon = new TeXFormula(latex).createTeXIcon(
                        display ? TeXConstants.STYLE_DISPLAY : TeXConstants.STYLE_TEXT, TEXT_SIZE_PX);
                return new Formula(latex, display, icon);
            } catch (JMathTeXException failure) {
                throw new IllegalArgumentException("Формула " + (display ? "$$" : "$") + latex
                        + (display ? "$$" : "$") + " не отрисовывается: " + failure.getMessage(), failure);
            }
        }

        /**
         * Элемент формулы. Нижний край замещаемого элемента стоит на базовой
         * линии строки, поэтому строчная формула опускается на свою глубину —
         * и её собственная базовая линия совпадает с базовой линией текста.
         * Размеры заданы явно в пикселях CSS: страница формулы меряется
         * в пунктах, по одному на пиксель рисунка, и движок её сжимает.
         */
        String element() {
            return "<img alt=\"\" src=\"data:application/pdf;base64,"
                    + Base64.getEncoder().encodeToString(pdf()) + "\""
                    + (display ? " class=\"display\"" : "")
                    + " style=\"width: " + icon.getIconWidth() + "px; height: " + icon.getIconHeight() + "px;"
                    + (display ? "" : " vertical-align: -" + icon.getIconDepth() + "px;")
                    + "\" />";
        }

        /** Одностраничный PDF с формулой во всю страницу. */
        private byte[] pdf() {
            return drawing(icon.getIconWidth(), icon.getIconHeight(), graphics -> icon.paintIcon(null, graphics, 0, 0));
        }
    }

    /**
     * Одностраничный PDF размером рисунка, нарисованного через Graphics2D
     * вектором (ADR-0058, п. 3): по пункту на пиксель CSS, движок вёрстки
     * ставит его по размерам элемента. Общий у формулы и рисунка.
     */
    static byte[] drawing(float width, float height, Consumer<Graphics2D> paint) {
        float pageWidth = Math.max(width, 1);
        float pageHeight = Math.max(height, 1);
        try (PDDocument document = new PDDocument()) {
            PdfBoxGraphics2D graphics = new PdfBoxGraphics2D(document, pageWidth, pageHeight);
            paint.accept(graphics);
            graphics.dispose();
            PDPage page = new PDPage(new PDRectangle(pageWidth, pageHeight));
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.drawForm(graphics.getXFormObject());
            }
            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            document.save(pdf);
            return pdf.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** Картинка Markdown — своей подписью: загружать её отрисовка не станет. */
    private record ImageAsCaption(HtmlWriter writer) implements NodeRenderer {

        @Override
        public Set<Class<? extends Node>> getNodeTypes() {
            return Set.of(Image.class);
        }

        @Override
        public void render(Node image) {
            for (Node child = image.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof Text text) {
                    writer.text(text.getLiteral());
                }
            }
        }
    }
}
