package ru.locus.problem;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.scilab.forge.jlatexmath.JMathTeXException;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;

/**
 * График функции — блок {@code ```graph} в Тексте Задачи (ADR-0073;
 * figure-graph, design.md, Р2, Р4, Р5, Р8).
 *
 * <p>Язык — строка на элемент русскими словами, первое слово говорит, что это:
 * <pre>
 * x от -1 до 2.5                      — ось; первая — горизонтальная, вторая — вертикальная
 * клетки 0.5                          — клетчатое поле, масштаб одинаковый
 * кривая y = 2^x, от 0 до 2, пунктиром — кривая по формуле от горизонтальной переменной
 * ломаная (0; 0) (1; 2), пунктиром    — не меньше двух точек
 * прямая y = 1/2, пунктиром           — прямая через всё поле
 * точка (1; 2) выколота, подпись A    — точка, подпись справа сверху
 * проекция x = 1, кривая 2, подписи x_1; y_1 — пунктир от точки кривой до осей
 * проекция (1; 2), подписи _; 2       — то же от заданной точки
 * засечка x = 1/6, подпись \frac{1}{6} — засечка на оси
 * подпись (1; 2) y = 2^x              — формула на поле левым нижним углом в точке
 * штриховка от 0 до 1/6               — штриховка отрезка горизонтальной оси
 * </pre>
 * Формула и числа — запись {@link GraphExpression}; координаты — через
 * {@code ;}, части строки отделяются запятой перед ключевым словом.
 * Подпись — запись формулы LaTeX без долларов, рисуется JLaTeXMath.
 *
 * <p>Значение кривой в точке проекции Система считает сама; график
 * с условием не сверяется (ADR-0055, п. 4). Неразбираемая запись — отказ
 * {@link IllegalArgumentException} с номером строки текста; элемент вне поля —
 * тоже отказ: он не нарисовался бы. Строка с пометкой {@code ⟦…⟧} —
 * сомнительный элемент, в отрисовке черновика он получает подложку.
 */
final class Graph implements Figure {

    /** Имя языка в ограде блока. */
    static final String LANGUAGE = "graph";

    /** Кегль подписей в пикселях CSS (Р4). */
    private static final float SIZE_PX = 14f;
    private static final float PLOT_WIDTH = 320f;
    private static final float PLOT_HEIGHT = 220f;
    private static final float CELL = 20f;
    private static final float MAX_PLOT_WIDTH = 480f;
    private static final float MAX_PLOT_HEIGHT = 360f;
    private static final float MARGIN = 24f;
    /** Насколько ось со стрелкой выходит за поле. */
    private static final float OVERHANG = 10f;
    private static final float ARROW = 7f;
    private static final float RADIUS = 3f;
    private static final float TICK = 3f;
    private static final float HATCH_BAND = 6f;
    private static final float HATCH_STEP = 4f;
    private static final float GAP = 4f;
    /** Отсчётов кривой на её промежутке (Р4). */
    static final int SAMPLES = 400;
    private static final Color DOUBT = new Color(255, 230, 128);
    private static final Color GRID = new Color(170, 170, 170);
    private static final float[] DASH = {4f, 3f};

    private static final Set<String> FILLED = Set.of("закрашена", "закрашенная");
    private static final Set<String> HOLLOW = Set.of("выколота", "выколотая");
    /** Пропуск в {@code , подписи P; Q}: подписи у этой оси нет. */
    private static final String NO_LABEL = "_";

    private static final Pattern AXIS = Pattern.compile("^([A-Za-z])\\s+от\\s+(.+?)\\s+до\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern EQUATION = Pattern.compile("^([A-Za-z])\\s*=\\s*(.*)$");
    private static final Pattern RANGE = Pattern.compile("^(.+?)\\s+до\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Начало части строки: запятая перед ключевым словом. */
    private static final Pattern PART = Pattern.compile(",\\s*(от|пунктиром|подписи|подпись|кривая)(?=\\s|$)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final Axis horizontal;
    private final Axis vertical;
    private final Grid grid;
    private final List<Curve> curves;
    private final List<Polyline> polylines;
    private final List<StraightLine> straightLines;
    private final List<Dot> dots;
    private final List<Projection> projections;
    private final List<Tick> ticks;
    private final List<Caption> captions;
    private final List<Hatch> hatches;
    private final float plotWidth;
    private final float plotHeight;

    private Graph(Axis horizontal, Axis vertical, Grid grid, List<Curve> curves, List<Polyline> polylines,
                  List<StraightLine> straightLines, List<Dot> dots, List<Projection> projections,
                  List<Tick> ticks, List<Caption> captions, List<Hatch> hatches) {
        this.horizontal = horizontal;
        this.vertical = vertical;
        this.grid = grid;
        this.curves = curves;
        this.polylines = polylines;
        this.straightLines = straightLines;
        this.dots = dots;
        this.projections = projections;
        this.ticks = ticks;
        this.captions = captions;
        this.hatches = hatches;
        if (grid == null) {
            plotWidth = PLOT_WIDTH;
            plotHeight = PLOT_HEIGHT;
        } else {
            double cellsWide = horizontal.span() / grid.step();
            double cellsHigh = vertical.span() / grid.step();
            double cell = Math.min(CELL, Math.min(MAX_PLOT_WIDTH / cellsWide, MAX_PLOT_HEIGHT / cellsHigh));
            plotWidth = (float) (cellsWide * cell);
            plotHeight = (float) (cellsHigh * cell);
        }
    }

    private record Label(String latex, TeXIcon icon) {

        float width() {
            return icon.getIconWidth();
        }

        float height() {
            return icon.getIconHeight();
        }
    }

    private record Axis(String name, double from, double to, Label label, boolean doubtful) {

        double span() {
            return to - from;
        }

        boolean contains(double value) {
            double slack = 1e-9 * span();
            return value >= from - slack && value <= to + slack;
        }

        /** Где стоит другая ось: на нуле, если он на поле, иначе на ближнем крае. */
        double origin() {
            return Math.max(from, Math.min(to, 0));
        }
    }

    private record Grid(double step, boolean doubtful) {
    }

    private record Curve(GraphExpression formula, double from, double to, boolean dashed, boolean doubtful) {

        double at(double x) {
            return formula.at(x);
        }

        boolean covers(double x) {
            double slack = 1e-9 * Math.max(to - from, 1e-12);
            return x >= from - slack && x <= to + slack;
        }
    }

    private record Polyline(List<Point2D.Double> vertices, boolean dashed, boolean doubtful) {
    }

    /** Прямая через всё поле: {@code vertical} — вида {@code x = c}. */
    private record StraightLine(boolean vertical, double value, boolean dashed, boolean doubtful) {
    }

    private record Dot(Point2D.Double at, boolean filled, Label label, boolean doubtful) {
    }

    /** Проекция точки на обе оси; подпись {@code null} — без неё. */
    private record Projection(Point2D.Double at, Label horizontalLabel, Label verticalLabel, boolean doubtful) {
    }

    /** Проекция до поиска значения кривой. */
    private record PendingProjection(String argument, double x, Point2D.Double at, Integer curve,
                                     Label horizontalLabel, Label verticalLabel, int line, boolean doubtful) {
    }

    /** Засечка: {@code onHorizontal} — на горизонтальной оси. */
    private record Tick(boolean onHorizontal, double value, Label label, boolean doubtful) {
    }

    private record Caption(Point2D.Double at, Label label, boolean doubtful) {
    }

    private record Hatch(double from, double to, boolean doubtful) {
    }

    /** Строка блока после снятия пометки. */
    private record Row(String word, String rest, int line, boolean doubtful) {
    }

    /** Строка, разрезанная на голову и части {@code , ключ значение}. */
    private record Parts(String head, Map<String, String> options) {

        String option(String key) {
            return options.get(key);
        }

        boolean has(String key) {
            return options.containsKey(key);
        }
    }

    // ---------------------------------------------------------------- разбор

    /**
     * Разбирает строки блока между оградами.
     *
     * @param body      строки блока без оград
     * @param fenceLine номер строки текста с открывающей оградой (с единицы)
     * @throws IllegalArgumentException запись не разбирается; текст называет строку
     */
    static Graph parse(List<String> body, int fenceLine) {
        List<Axis> axes = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (int index = 0; index < body.size(); index++) {
            int line = fenceLine + 1 + index;
            String raw = body.get(index);
            boolean doubtful = raw.indexOf(DoubtMarks.OPEN) >= 0 || raw.indexOf(DoubtMarks.CLOSE) >= 0;
            String text = DoubtMarks.strip(raw).strip();
            if (text.isEmpty()) {
                continue;
            }
            String[] head = text.split("\\s+", 2);
            if (head[0].length() == 1 && isLatin(head[0].charAt(0))) {
                if (axes.size() == 2) {
                    throw refusal(line, "третья ось: у графика две оси, горизонтальная и вертикальная");
                }
                Axis axis = axis(text, line, doubtful);
                if (!axes.isEmpty() && axes.getFirst().name().equals(axis.name())) {
                    throw refusal(line, "ось " + axis.name() + " уже есть; у осей разные имена");
                }
                axes.add(axis);
                continue;
            }
            rows.add(new Row(head[0].toLowerCase(Locale.ROOT), head.length > 1 ? head[1].strip() : "", line, doubtful));
        }
        if (axes.size() < 2) {
            throw refusal(fenceLine, (axes.isEmpty() ? "в блоке graph нет осей" : "в блоке graph одна ось")
                    + ": первой строкой — горизонтальная «x от -1 до 3», второй — вертикальная «y от -1 до 5»");
        }
        Axis horizontal = axes.get(0);
        Axis vertical = axes.get(1);

        Grid grid = null;
        List<Curve> curves = new ArrayList<>();
        List<Polyline> polylines = new ArrayList<>();
        List<StraightLine> straightLines = new ArrayList<>();
        List<Dot> dots = new ArrayList<>();
        List<PendingProjection> pending = new ArrayList<>();
        List<Tick> ticks = new ArrayList<>();
        List<Caption> captions = new ArrayList<>();
        List<Hatch> hatches = new ArrayList<>();
        for (Row row : rows) {
            switch (row.word()) {
                case "клетки" -> {
                    if (grid != null) {
                        throw refusal(row.line(), "строка клеток уже была");
                    }
                    grid = grid(row);
                }
                case "кривая" -> curves.add(curve(row, horizontal, vertical));
                case "ломаная" -> polylines.add(polyline(row, horizontal, vertical));
                case "прямая" -> straightLines.add(straightLine(row, horizontal, vertical));
                case "точка" -> dots.add(dot(row, horizontal, vertical));
                case "проекция" -> pending.add(projection(row, horizontal, vertical));
                case "засечка" -> ticks.add(tick(row, horizontal, vertical));
                case "подпись" -> captions.add(caption(row, horizontal, vertical));
                case "штриховка" -> hatches.add(hatch(row, horizontal));
                default -> throw refusal(row.line(), "неизвестное слово «" + row.word()
                        + "»: строка блока graph — ось «x от -1 до 3» или начинается словом клетки, кривая, "
                        + "ломаная, прямая, точка, проекция, засечка, подпись или штриховка");
            }
        }
        List<Projection> projections = new ArrayList<>();
        for (PendingProjection projection : pending) {
            projections.add(resolve(projection, curves, horizontal, vertical));
        }
        return new Graph(horizontal, vertical, grid, List.copyOf(curves), List.copyOf(polylines),
                List.copyOf(straightLines), List.copyOf(dots), List.copyOf(projections), List.copyOf(ticks),
                List.copyOf(captions), List.copyOf(hatches));
    }

    private static Axis axis(String text, int line, boolean doubtful) {
        Matcher matcher = AXIS.matcher(text);
        if (!matcher.matches()) {
            throw refusal(line, "строка оси — «x от -1 до 3»: имя, затем от и до");
        }
        String name = matcher.group(1);
        if (name.equalsIgnoreCase("e")) {
            throw refusal(line, "имя оси e занято числом e; возьмите другую букву");
        }
        double from = number(matcher.group(2), line, "начало оси");
        double to = number(matcher.group(3), line, "конец оси");
        if (from >= to) {
            throw refusal(line, "промежуток оси пуст: «от» должно быть меньше «до»");
        }
        return new Axis(name, from, to, label(name, line), doubtful);
    }

    private static Grid grid(Row row) {
        if (row.rest().isEmpty()) {
            return new Grid(1, row.doubtful());
        }
        double step = number(row.rest(), row.line(), "шаг клеток");
        if (step <= 0) {
            throw refusal(row.line(), "шаг клеток должен быть больше нуля");
        }
        return new Grid(step, row.doubtful());
    }

    private static Curve curve(Row row, Axis horizontal, Axis vertical) {
        Parts parts = parts(row, "от", "пунктиром");
        Matcher matcher = EQUATION.matcher(parts.head());
        if (!matcher.matches() || !matcher.group(1).equals(vertical.name())) {
            throw refusal(row.line(), "кривая записывается «кривая " + vertical.name() + " = формула от "
                    + horizontal.name() + "»");
        }
        GraphExpression formula;
        try {
            formula = GraphExpression.parse(matcher.group(2), horizontal.name());
        } catch (IllegalArgumentException failure) {
            throw refusal(row.line(), "формула кривой «" + matcher.group(2).strip() + "»: " + failure.getMessage());
        }
        double from = horizontal.from();
        double to = horizontal.to();
        if (parts.has("от")) {
            double[] range = range(parts.option("от"), row.line(), "промежуток кривой");
            from = Math.max(from, range[0]);
            to = Math.min(to, range[1]);
            if (from >= to) {
                throw refusal(row.line(), "промежуток кривой лежит вне поля по оси " + horizontal.name());
            }
        }
        Curve curve = new Curve(formula, from, to, dashed(parts, row), row.doubtful());
        boolean defined = false;
        for (int index = 0; index <= SAMPLES && !defined; index++) {
            defined = Double.isFinite(curve.at(from + (to - from) * index / SAMPLES));
        }
        if (!defined) {
            throw refusal(row.line(), "кривая не определена ни в одной точке поля");
        }
        return curve;
    }

    private static Polyline polyline(Row row, Axis horizontal, Axis vertical) {
        Parts parts = parts(row, "пунктиром");
        List<Point2D.Double> vertices = new ArrayList<>();
        String rest = points(parts.head(), row.line(), vertices);
        if (!rest.isEmpty()) {
            throw refusal(row.line(), "у ломаной только точки: «ломаная (-3; 0) (-1; 2) (2; 2)»");
        }
        if (vertices.size() < 2) {
            throw refusal(row.line(), "у ломаной не меньше двух точек: «ломаная (-3; 0) (-1; 2)»");
        }
        for (Point2D.Double vertex : vertices) {
            inside(vertex, horizontal, vertical, row.line(), "вершина ломаной");
        }
        return new Polyline(List.copyOf(vertices), dashed(parts, row), row.doubtful());
    }

    private static StraightLine straightLine(Row row, Axis horizontal, Axis vertical) {
        Parts parts = parts(row, "пунктиром");
        Matcher matcher = EQUATION.matcher(parts.head());
        if (!matcher.matches() || !matcher.group(1).equals(horizontal.name())
                && !matcher.group(1).equals(vertical.name())) {
            throw refusal(row.line(), "прямая записывается «прямая " + vertical.name() + " = 2» или «прямая "
                    + horizontal.name() + " = 1»");
        }
        boolean isVertical = matcher.group(1).equals(horizontal.name());
        Axis along = isVertical ? horizontal : vertical;
        double value = number(matcher.group(2), row.line(), "значение прямой");
        if (!along.contains(value)) {
            throw refusal(row.line(), "прямая " + along.name() + " = " + matcher.group(2).strip()
                    + " лежит вне поля");
        }
        return new StraightLine(isVertical, value, dashed(parts, row), row.doubtful());
    }

    private static Dot dot(Row row, Axis horizontal, Axis vertical) {
        Parts parts = parts(row, "подпись");
        List<Point2D.Double> found = new ArrayList<>();
        String kind = points(parts.head(), row.line(), found).toLowerCase(Locale.ROOT);
        if (found.size() != 1) {
            throw refusal(row.line(), "у точки одна пара координат: «точка (1; 2) закрашена»");
        }
        boolean filled = FILLED.contains(kind);
        if (!filled && !HOLLOW.contains(kind)) {
            throw refusal(row.line(), "у точки нет вида: после координат — «закрашена» или «выколота»");
        }
        Point2D.Double at = found.getFirst();
        inside(at, horizontal, vertical, row.line(), "точка");
        return new Dot(at, filled, optionalLabel(parts, "подпись", row), row.doubtful());
    }

    private static PendingProjection projection(Row row, Axis horizontal, Axis vertical) {
        Parts parts = parts(row, "кривая", "подписи");
        Label horizontalLabel = null;
        Label verticalLabel = null;
        if (parts.has("подписи")) {
            String[] labels = parts.option("подписи").split(";", -1);
            if (labels.length != 2) {
                throw refusal(row.line(), "подписи проекции — две через точку с запятой: «, подписи x_1; y_1», "
                        + "пропуск — «_»");
            }
            horizontalLabel = projectionLabel(labels[0], row.line());
            verticalLabel = projectionLabel(labels[1], row.line());
        }
        Integer curve = null;
        if (parts.has("кривая")) {
            try {
                curve = Integer.parseInt(parts.option("кривая"));
            } catch (NumberFormatException notNumber) {
                throw refusal(row.line(), "номер кривой «" + parts.option("кривая")
                        + "» — не число; кривые нумеруются по порядку строк с 1");
            }
        }
        if (parts.head().startsWith("(")) {
            if (curve != null) {
                throw refusal(row.line(), "у проекции точки нет кривой: «проекция (1; 2)» или «проекция "
                        + horizontal.name() + " = 1, кривая 2»");
            }
            List<Point2D.Double> found = new ArrayList<>();
            String rest = points(parts.head(), row.line(), found);
            if (found.size() != 1 || !rest.isEmpty()) {
                throw refusal(row.line(), "у проекции одна точка: «проекция (1; 2)»");
            }
            inside(found.getFirst(), horizontal, vertical, row.line(), "точка проекции");
            return new PendingProjection(null, 0, found.getFirst(), null, horizontalLabel, verticalLabel,
                    row.line(), row.doubtful());
        }
        Matcher matcher = EQUATION.matcher(parts.head());
        if (!matcher.matches() || !matcher.group(1).equals(horizontal.name())) {
            throw refusal(row.line(), "проекция записывается «проекция " + horizontal.name()
                    + " = 1» или «проекция (1; 2)»");
        }
        String argument = matcher.group(2).strip();
        double x = number(argument, row.line(), "значение проекции");
        if (!horizontal.contains(x)) {
            throw refusal(row.line(), "проекция " + horizontal.name() + " = " + argument + " лежит вне поля");
        }
        return new PendingProjection(argument, x, null, curve, horizontalLabel, verticalLabel, row.line(),
                row.doubtful());
    }

    /**
     * Точка проекции по {@code a}: значение названной кривой или кривых,
     * в промежуток которых {@code a} попадает (Р8).
     */
    private static Projection resolve(PendingProjection pending, List<Curve> curves, Axis horizontal, Axis vertical) {
        if (pending.at() != null) {
            return new Projection(pending.at(), pending.horizontalLabel(), pending.verticalLabel(), pending.doubtful());
        }
        int line = pending.line();
        String where = horizontal.name() + " = " + pending.argument();
        if (curves.isEmpty()) {
            throw refusal(line, "проекция по " + where + " ищет точку на кривой, а кривых в блоке нет; "
                    + "проекция заданной точки — «проекция (1; 2)»");
        }
        double y;
        if (pending.curve() != null) {
            int number = pending.curve();
            if (number < 1 || number > curves.size()) {
                throw refusal(line, "кривой " + number + " нет: кривых в блоке " + curves.size()
                        + ", нумеруются по порядку строк с 1");
            }
            Curve curve = curves.get(number - 1);
            y = curve.at(pending.x());
            if (!curve.covers(pending.x()) || !Double.isFinite(y)) {
                throw refusal(line, "кривая " + number + " не определена при " + where);
            }
        } else {
            List<Double> values = new ArrayList<>();
            for (Curve curve : curves) {
                double value = curve.at(pending.x());
                if (curve.covers(pending.x()) && Double.isFinite(value)) {
                    values.add(value);
                }
            }
            if (values.isEmpty()) {
                throw refusal(line, "ни одна кривая не определена при " + where);
            }
            y = values.getFirst();
            for (double value : values) {
                if (Math.abs(value - y) > 1e-9 * vertical.span()) {
                    throw refusal(line, "при " + where + " кривые дают разные значения — назовите кривую: "
                            + "«, кривая N», N — номер строки кривой по порядку");
                }
            }
        }
        Point2D.Double at = new Point2D.Double(pending.x(), y);
        if (!vertical.contains(y)) {
            throw refusal(line, "точка проекции по " + where + " лежит вне поля: кривая там выше или ниже оси "
                    + vertical.name());
        }
        return new Projection(at, pending.horizontalLabel(), pending.verticalLabel(), pending.doubtful());
    }

    private static Tick tick(Row row, Axis horizontal, Axis vertical) {
        Parts parts = parts(row, "подпись");
        Matcher matcher = EQUATION.matcher(parts.head());
        if (!matcher.matches() || !matcher.group(1).equals(horizontal.name())
                && !matcher.group(1).equals(vertical.name())) {
            throw refusal(row.line(), "засечка записывается «засечка " + horizontal.name() + " = 1» или «засечка "
                    + vertical.name() + " = 2»");
        }
        boolean onHorizontal = matcher.group(1).equals(horizontal.name());
        Axis axis = onHorizontal ? horizontal : vertical;
        String written = matcher.group(2).strip();
        double value = number(written, row.line(), "значение засечки");
        if (!axis.contains(value)) {
            throw refusal(row.line(), "засечка " + axis.name() + " = " + written + " лежит вне поля");
        }
        Label label = parts.has("подпись") ? optionalLabel(parts, "подпись", row) : label(written, row.line());
        return new Tick(onHorizontal, value, label, row.doubtful());
    }

    private static Caption caption(Row row, Axis horizontal, Axis vertical) {
        List<Point2D.Double> found = new ArrayList<>();
        String latex = points(row.rest(), row.line(), found, 1);
        if (found.size() != 1 || latex.isEmpty()) {
            throw refusal(row.line(), "подпись записывается «подпись (1; 2) y = 2^x»: точка, затем формула");
        }
        inside(found.getFirst(), horizontal, vertical, row.line(), "подпись");
        return new Caption(found.getFirst(), label(latex, row.line()), row.doubtful());
    }

    private static Hatch hatch(Row row, Axis horizontal) {
        String rest = row.rest();
        if (!rest.toLowerCase(Locale.ROOT).startsWith("от ")) {
            throw refusal(row.line(), "штриховка записывается «штриховка от 0 до 1/6»");
        }
        double[] range = range(rest.substring(3), row.line(), "штриховка");
        if (!horizontal.contains(range[0]) || !horizontal.contains(range[1])) {
            throw refusal(row.line(), "штриховка выходит за поле по оси " + horizontal.name());
        }
        return new Hatch(range[0], range[1], row.doubtful());
    }

    /** {@code A до B} с {@code A < B}. */
    private static double[] range(String text, int line, String what) {
        Matcher matcher = RANGE.matcher(text.strip());
        if (!matcher.matches()) {
            throw refusal(line, what + " — «от A до B»");
        }
        double from = number(matcher.group(1), line, "начало: " + what);
        double to = number(matcher.group(2), line, "конец: " + what);
        if (from >= to) {
            throw refusal(line, what + " пуст: «от» должно быть меньше «до»");
        }
        return new double[] {from, to};
    }

    /**
     * Читает точки {@code (x; y)} с начала текста и возвращает остаток.
     * Скобки внутри координат ({@code (pi/2; sin(1))}) учитываются.
     */
    private static String points(String text, int line, List<Point2D.Double> found) {
        return points(text, line, found, Integer.MAX_VALUE);
    }

    private static String points(String text, int line, List<Point2D.Double> found, int limit) {
        int at = 0;
        while (found.size() < limit) {
            while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
                at++;
            }
            if (at >= text.length() || text.charAt(at) != '(') {
                break;
            }
            int depth = 0;
            int semicolon = -1;
            int close = -1;
            for (int index = at; index < text.length() && close < 0; index++) {
                char c = text.charAt(index);
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        close = index;
                    }
                } else if (c == ';' && depth == 1) {
                    if (semicolon >= 0) {
                        throw refusal(line, "у точки две координаты: «(1; 2)»");
                    }
                    semicolon = index;
                }
            }
            if (close < 0) {
                throw refusal(line, "не закрыта скобка точки: «(1; 2)»");
            }
            if (semicolon < 0) {
                throw refusal(line, "координаты точки — через точку с запятой: «(1; 2)»");
            }
            double x = number(text.substring(at + 1, semicolon), line, "координата точки");
            double y = number(text.substring(semicolon + 1, close), line, "координата точки");
            found.add(new Point2D.Double(x, y));
            at = close + 1;
        }
        return text.substring(at).strip();
    }

    private static void inside(Point2D.Double point, Axis horizontal, Axis vertical, int line, String what) {
        if (!horizontal.contains(point.x) || !vertical.contains(point.y)) {
            throw refusal(line, what + " (" + format(point.x) + "; " + format(point.y) + ") лежит вне поля");
        }
    }

    private static String format(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e15
                ? String.valueOf((long) value)
                : String.valueOf(value);
    }

    /**
     * Режет строку на голову и части {@code , ключ значение}. Часть ищется
     * только по ключевому слову после запятой, так что запятая
     * в {@code log(2, x)} частью не считается; подпись забирает остаток строки.
     */
    private static Parts parts(Row row, String... allowed) {
        String rest = row.rest();
        Matcher matcher = PART.matcher(rest);
        Map<String, String> options = new LinkedHashMap<>();
        String head = null;
        String key = null;
        int start = 0;
        while ((key == null || !key.startsWith("подпис")) && matcher.find()) {
            String piece = rest.substring(start, matcher.start()).strip();
            if (key == null) {
                head = piece;
            } else {
                putPart(options, key, piece, row);
            }
            key = matcher.group(1).toLowerCase(Locale.ROOT);
            start = matcher.end();
        }
        String piece = rest.substring(start).strip();
        if (key == null) {
            head = piece;
        } else {
            putPart(options, key, piece, row);
        }
        for (String found : options.keySet()) {
            if (!List.of(allowed).contains(found)) {
                throw refusal(row.line(), "у строки «" + row.word() + "» нет части «, " + found + "»");
            }
        }
        return new Parts(head, options);
    }

    private static void putPart(Map<String, String> options, String key, String value, Row row) {
        if (options.putIfAbsent(key, value) != null) {
            throw refusal(row.line(), "часть «, " + key + "» повторена");
        }
    }

    private static boolean dashed(Parts parts, Row row) {
        if (!parts.has("пунктиром")) {
            return false;
        }
        if (!parts.option("пунктиром").isEmpty()) {
            throw refusal(row.line(), "после «, пунктиром» ничего не пишется: «пунктиром» — последнее слово части");
        }
        return true;
    }

    private static Label optionalLabel(Parts parts, String key, Row row) {
        if (!parts.has(key)) {
            return null;
        }
        String latex = parts.option(key);
        if (latex.isEmpty()) {
            throw refusal(row.line(), "пустая подпись: «, подпись A»");
        }
        return label(latex, row.line());
    }

    private static Label projectionLabel(String text, int line) {
        String latex = text.strip();
        if (latex.isEmpty()) {
            throw refusal(line, "пустая подпись проекции; без подписи — «_»");
        }
        return latex.equals(NO_LABEL) ? null : label(latex, line);
    }

    private static double number(String text, int line, String what) {
        try {
            return GraphExpression.number(text);
        } catch (IllegalArgumentException failure) {
            throw refusal(line, what + " «" + text.strip() + "»: " + failure.getMessage());
        }
    }

    private static Label label(String latex, int line) {
        try {
            TeXIcon icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_TEXT, SIZE_PX);
            return new Label(latex, icon);
        } catch (JMathTeXException failure) {
            throw refusal(line, "подпись «" + latex + "» не отрисовывается: " + failure.getMessage());
        }
    }

    private static boolean isLatin(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static IllegalArgumentException refusal(int line, String reason) {
        return new IllegalArgumentException("Строка " + line + ": " + reason);
    }

    // ---------------------------------------------------------------- геометрия для проверки записи

    /** Точки, от которых идут проекции, в координатах осей, в порядке строк. */
    List<Point2D.Double> projectionPoints() {
        List<Point2D.Double> points = new ArrayList<>();
        for (Projection projection : projections) {
            points.add(projection.at());
        }
        return points;
    }

    /** Промежуток кривой {@code number} (с 1) по горизонтальной оси, обрезанный полем. */
    double[] curveRange(int number) {
        Curve curve = curves.get(number - 1);
        return new double[] {curve.from(), curve.to()};
    }

    /** Вершины ломаной {@code number} (с 1) в пикселях рисунка. */
    List<Point2D.Float> polylinePixels(int number) {
        List<Point2D.Float> pixels = new ArrayList<>();
        for (Point2D.Double vertex : polylines.get(number - 1).vertices()) {
            pixels.add(pixel(vertex.x, vertex.y));
        }
        return pixels;
    }

    /** Точка координат осей в пикселях рисунка. */
    Point2D.Float pixel(double x, double y) {
        return new Point2D.Float(px(x), py(y));
    }

    /** Участки кривой {@code number} (с 1) в пикселях рисунка, как они рисуются. */
    List<Path2D.Float> curvePixels(int number) {
        return curvePaths(curves.get(number - 1));
    }

    // ---------------------------------------------------------------- рисунок

    @Override
    public float width() {
        return MARGIN + plotWidth + MARGIN;
    }

    @Override
    public float height() {
        return MARGIN + plotHeight + MARGIN;
    }

    /** Рисует график в одностраничный PDF размером рисунка. */
    @Override
    public byte[] pdf(boolean highlight) {
        return ProblemTextRendering.drawing(width(), height(), graphics -> paint(graphics, highlight));
    }

    private float px(double x) {
        return (float) (MARGIN + (x - horizontal.from()) / horizontal.span() * plotWidth);
    }

    private float py(double y) {
        return (float) (MARGIN + (vertical.to() - y) / vertical.span() * plotHeight);
    }

    private Rectangle2D.Float plot() {
        return new Rectangle2D.Float(MARGIN, MARGIN, plotWidth, plotHeight);
    }

    private float axisX() {
        return px(horizontal.origin());
    }

    private float axisY() {
        return py(vertical.origin());
    }

    /**
     * Участки кривой: 400 отсчётов, разрыв там, где значения нет, и там,
     * где соседние отсчёты лежат за полем по разные стороны (асимптота).
     * Отсчёт далеко за полем притягивается по прямой к полосе в размах оси,
     * чтобы вид участка в поле не менялся, а числа оставались конечными.
     */
    private List<Path2D.Float> curvePaths(Curve curve) {
        List<Path2D.Float> paths = new ArrayList<>();
        double low = vertical.from() - vertical.span();
        double high = vertical.to() + vertical.span();
        Path2D.Float path = null;
        double previousX = Double.NaN;
        double previousY = Double.NaN;
        for (int index = 0; index <= SAMPLES; index++) {
            double x = curve.from() + (curve.to() - curve.from()) * index / SAMPLES;
            double y = curve.at(x);
            boolean defined = Double.isFinite(y);
            boolean connected = defined && Double.isFinite(previousY)
                    && !(previousY > vertical.to() && y < vertical.from())
                    && !(previousY < vertical.from() && y > vertical.to());
            if (connected) {
                boolean outside = (y > high || y < low) && (previousY > high || previousY < low)
                        && (y > high) == (previousY > high);
                if (outside) {
                    path = null;
                } else {
                    double[] start = pulled(previousX, previousY, x, y, low, high);
                    double[] end = pulled(x, y, previousX, previousY, low, high);
                    if (path == null) {
                        path = new Path2D.Float();
                        path.moveTo(px(start[0]), py(start[1]));
                        paths.add(path);
                    }
                    path.lineTo(px(end[0]), py(end[1]));
                    if (end[1] != y) {
                        path = null;
                    }
                }
            } else {
                path = null;
            }
            previousX = x;
            previousY = defined ? y : Double.NaN;
        }
        return paths;
    }

    /** Отсчёт {@code (x, y)}, притянутый по отрезку к {@code (otherX, otherY)} в полосу {@code [low; high]}. */
    private static double[] pulled(double x, double y, double otherX, double otherY, double low, double high) {
        if (y >= low && y <= high) {
            return new double[] {x, y};
        }
        double bound = y > high ? high : low;
        double t = (bound - otherY) / (y - otherY);
        return new double[] {otherX + (x - otherX) * t, bound};
    }

    private static Stroke stroke(float width, boolean dashed) {
        return dashed
                ? new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, DASH, 0f)
                : new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    private Path2D.Float polylinePath(Polyline polyline) {
        Path2D.Float path = new Path2D.Float();
        Point2D.Double first = polyline.vertices().getFirst();
        path.moveTo(px(first.x), py(first.y));
        for (Point2D.Double vertex : polyline.vertices().subList(1, polyline.vertices().size())) {
            path.lineTo(px(vertex.x), py(vertex.y));
        }
        return path;
    }

    private Line2D.Float straightLineShape(StraightLine line) {
        return line.vertical()
                ? new Line2D.Float(px(line.value()), MARGIN, px(line.value()), MARGIN + plotHeight)
                : new Line2D.Float(MARGIN, py(line.value()), MARGIN + plotWidth, py(line.value()));
    }

    private List<Line2D.Float> projectionLines(Projection projection) {
        float x = px(projection.at().x);
        float y = py(projection.at().y);
        return List.of(new Line2D.Float(x, y, x, axisY()), new Line2D.Float(x, y, axisX(), y));
    }

    private void paint(Graphics2D g, boolean highlight) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (highlight) {
            paintDoubts(g);
        }
        if (grid != null) {
            paintGrid(g);
        }
        g.setColor(Color.BLACK);
        paintHatches(g);
        paintAxes(g);

        Shape clip = g.getClip();
        g.clip(plot());
        for (StraightLine line : straightLines) {
            g.setStroke(stroke(1f, line.dashed()));
            g.draw(straightLineShape(line));
        }
        for (Polyline polyline : polylines) {
            g.setStroke(stroke(1.5f, polyline.dashed()));
            g.draw(polylinePath(polyline));
        }
        for (Curve curve : curves) {
            g.setStroke(stroke(1.5f, curve.dashed()));
            for (Path2D.Float path : curvePaths(curve)) {
                g.draw(path);
            }
        }
        g.setStroke(stroke(0.75f, true));
        for (Projection projection : projections) {
            for (Line2D.Float line : projectionLines(projection)) {
                g.draw(line);
            }
        }
        g.setClip(clip);

        g.setStroke(new BasicStroke(1f));
        for (Projection projection : projections) {
            paintProjectionLabels(g, projection);
        }
        for (Tick tick : ticks) {
            paintTick(g, tick);
        }
        for (Dot dot : dots) {
            float x = px(dot.at().x);
            float y = py(dot.at().y);
            Ellipse2D.Float circle = new Ellipse2D.Float(x - RADIUS, y - RADIUS, 2 * RADIUS, 2 * RADIUS);
            g.setColor(dot.filled() ? Color.BLACK : Color.WHITE);
            g.fill(circle);
            g.setColor(Color.BLACK);
            g.draw(circle);
            if (dot.label() != null) {
                paintLabel(g, dot.label(), x + GAP, y - GAP - dot.label().height());
            }
        }
        for (Caption caption : captions) {
            paintLabel(g, caption.label(), px(caption.at().x), py(caption.at().y) - caption.label().height());
        }
    }

    private void paintGrid(Graphics2D g) {
        g.setColor(GRID);
        g.setStroke(new BasicStroke(0.5f));
        double step = grid.step();
        for (double k = Math.ceil(horizontal.from() / step - 1e-9); k * step <= horizontal.to() + 1e-9 * step; k++) {
            float x = px(k * step);
            g.draw(new Line2D.Float(x, MARGIN, x, MARGIN + plotHeight));
        }
        for (double k = Math.ceil(vertical.from() / step - 1e-9); k * step <= vertical.to() + 1e-9 * step; k++) {
            float y = py(k * step);
            g.draw(new Line2D.Float(MARGIN, y, MARGIN + plotWidth, y));
        }
    }

    private void paintHatches(Graphics2D g) {
        g.setStroke(new BasicStroke(0.8f));
        float axis = axisY();
        for (Hatch hatch : hatches) {
            float left = px(hatch.from());
            float right = px(hatch.to());
            Shape clip = g.getClip();
            g.clip(new Rectangle2D.Float(left, axis - HATCH_BAND, right - left, HATCH_BAND));
            for (float at = left - HATCH_BAND; at < right; at += HATCH_STEP) {
                g.draw(new Line2D.Float(at, axis, at + HATCH_BAND, axis - HATCH_BAND));
            }
            g.setClip(clip);
        }
    }

    private void paintAxes(Graphics2D g) {
        g.setStroke(new BasicStroke(1f));
        float axisX = axisX();
        float axisY = axisY();
        float right = MARGIN + plotWidth + OVERHANG;
        float top = MARGIN - OVERHANG;
        g.draw(new Line2D.Float(MARGIN, axisY, right - ARROW + 1, axisY));
        g.draw(new Line2D.Float(axisX, MARGIN + plotHeight, axisX, top + ARROW - 1));
        Path2D.Float arrows = new Path2D.Float();
        arrows.moveTo(right, axisY);
        arrows.lineTo(right - ARROW, axisY - 3);
        arrows.lineTo(right - ARROW, axisY + 3);
        arrows.closePath();
        arrows.moveTo(axisX, top);
        arrows.lineTo(axisX - 3, top + ARROW);
        arrows.lineTo(axisX + 3, top + ARROW);
        arrows.closePath();
        g.fill(arrows);
        Label across = horizontal.label();
        paintLabel(g, across, right - across.width(), axisY + GAP);
        paintLabel(g, vertical.label(), axisX + GAP + 2, top - 2);
        if (horizontal.contains(0) && vertical.contains(0)) {
            Label zero = label("0", 0);
            paintLabel(g, zero, axisX - zero.width() - 3, axisY + 3);
        }
    }

    private void paintProjectionLabels(Graphics2D g, Projection projection) {
        float x = px(projection.at().x);
        float y = py(projection.at().y);
        Label below = projection.horizontalLabel();
        if (below != null) {
            float top = y <= axisY() ? axisY() + GAP : axisY() - GAP - below.height();
            paintLabel(g, below, x - below.width() / 2, top);
        }
        Label beside = projection.verticalLabel();
        if (beside != null) {
            float left = x >= axisX() ? axisX() - GAP - beside.width() : axisX() + GAP;
            paintLabel(g, beside, left, y - beside.height() / 2);
        }
    }

    private void paintTick(Graphics2D g, Tick tick) {
        Label label = tick.label();
        if (tick.onHorizontal()) {
            float x = px(tick.value());
            g.draw(new Line2D.Float(x, axisY() - TICK, x, axisY() + TICK));
            paintLabel(g, label, x - label.width() / 2, axisY() + TICK + 2);
        } else {
            float y = py(tick.value());
            g.draw(new Line2D.Float(axisX() - TICK, y, axisX() + TICK, y));
            paintLabel(g, label, axisX() - TICK - 2 - label.width(), y - label.height() / 2);
        }
    }

    /** Подложка под сомнительными элементами (Р5): широкий штрих под линией, прямоугольник под точкой. */
    private void paintDoubts(Graphics2D g) {
        g.setColor(DOUBT);
        Stroke wide = new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        if (grid != null && grid.doubtful()) {
            g.fill(plot());
        }
        if (horizontal.doubtful()) {
            g.fill(new Rectangle2D.Float(MARGIN - 2, axisY() - 4, plotWidth + OVERHANG + 4, 8));
        }
        if (vertical.doubtful()) {
            g.fill(new Rectangle2D.Float(axisX() - 4, MARGIN - OVERHANG - 2, 8, plotHeight + OVERHANG + 4));
        }
        Shape clip = g.getClip();
        g.clip(plot());
        g.setStroke(wide);
        for (StraightLine line : straightLines) {
            if (line.doubtful()) {
                g.draw(straightLineShape(line));
            }
        }
        for (Polyline polyline : polylines) {
            if (polyline.doubtful()) {
                g.draw(polylinePath(polyline));
            }
        }
        for (Curve curve : curves) {
            if (curve.doubtful()) {
                for (Path2D.Float path : curvePaths(curve)) {
                    g.draw(path);
                }
            }
        }
        for (Projection projection : projections) {
            if (projection.doubtful()) {
                for (Line2D.Float line : projectionLines(projection)) {
                    g.draw(line);
                }
            }
        }
        g.setClip(clip);
        for (Hatch hatch : hatches) {
            if (hatch.doubtful()) {
                g.fill(new Rectangle2D.Float(px(hatch.from()) - 2, axisY() - HATCH_BAND - 2,
                        px(hatch.to()) - px(hatch.from()) + 4, HATCH_BAND + 4));
            }
        }
        for (Tick tick : ticks) {
            if (tick.doubtful()) {
                Label label = tick.label();
                if (tick.onHorizontal()) {
                    float x = px(tick.value());
                    float half = Math.max(label.width() / 2, TICK) + 3;
                    g.fill(new Rectangle2D.Float(x - half, axisY() - TICK - 2, 2 * half,
                            2 * TICK + 4 + label.height() + 2));
                } else {
                    float y = py(tick.value());
                    float half = Math.max(label.height() / 2, TICK) + 3;
                    g.fill(new Rectangle2D.Float(axisX() - TICK - 4 - label.width(), y - half,
                            label.width() + 2 * TICK + 6, 2 * half));
                }
            }
        }
        for (Dot dot : dots) {
            if (dot.doubtful()) {
                float x = px(dot.at().x);
                float y = py(dot.at().y);
                float labelWidth = dot.label() == null ? 0 : dot.label().width() + GAP;
                float labelHeight = dot.label() == null ? 0 : dot.label().height() + GAP;
                g.fill(new Rectangle2D.Float(x - RADIUS - 3, y - RADIUS - 3 - labelHeight,
                        2 * RADIUS + 6 + labelWidth, 2 * RADIUS + 6 + labelHeight));
            }
        }
        for (Caption caption : captions) {
            if (caption.doubtful()) {
                Label label = caption.label();
                g.fill(new Rectangle2D.Float(px(caption.at().x) - 3, py(caption.at().y) - label.height() - 3,
                        label.width() + 6, label.height() + 6));
            }
        }
    }

    private static void paintLabel(Graphics2D g, Label label, float left, float top) {
        label.icon().setForeground(Color.BLACK);
        label.icon().paintIcon(null, g, Math.round(left), Math.round(top));
    }
}
