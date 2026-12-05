package ru.locus.problem;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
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
 * Числовая прямая — блок {@code ```numberline} в Тексте Задачи
 * (ADR-0069; figure-number-line, design.md, Р1, Р3).
 *
 * <p>Язык — строка на элемент русскими словами: {@code точка <метка>
 * закрашена|выколота}, {@code знаки + − …}, {@code штриховка от A до B}
 * (или только {@code от A}, только {@code до B}), {@code переменная x}.
 * В строке знаков слово-пропуск {@code _} (или {@code ·}) занимает место
 * знака, и над его интервалом ничего не рисуется (numberline-blank-sign).
 * Система неравенств рисуется ярусами: {@code рамка от A до B, ярус N},
 * {@code луч от A, ярус N}, {@code луч до B, ярус N} — условие на своей
 * высоте; пересечение не вычисляется, его указывает строка штриховки
 * (numberline-tiers).
 * Метка — запись формулы LaTeX без долларов, рисуется JLaTeXMath.
 *
 * <p>Разбирается только <b>запись</b>: точки стоят в порядке строк равными
 * промежутками, значения меток не сравниваются, знаки и штриховка
 * по смыслу не проверяются (ADR-0055, п. 4). Неразбираемая запись — отказ
 * {@link IllegalArgumentException} с номером строки текста.
 *
 * <p>Строка с пометкой {@code ⟦…⟧} — сомнительный элемент: знаки пометки
 * снимаются, а в отрисовке черновика элемент получает подложку
 * (Р4). Подложка — единственный не чёрно-белый цвет рисунка.
 */
final class NumberLine {

    /** Имя языка в ограде блока. */
    static final String LANGUAGE = "numberline";

    /** Кегль меток и знаков в пикселях CSS — тот же, что у текста и формул. */
    private static final float SIZE_PX = 16f;
    /** Наибольшая ширина рисунка в пикселях CSS: ширина текста страницы A4 с полями 20 мм — около 640. */
    private static final float MAX_WIDTH = 600f;
    private static final float MIN_STEP = 40f;
    private static final float STEP = 64f;
    private static final float MARGIN = 36f;
    private static final float ARROW = 8f;
    private static final float RADIUS = 3.5f;
    private static final float HATCH_BAND = 10f;
    private static final float HATCH_STEP = 6f;
    private static final float GAP = 4f;
    /** Расстояние между соседними ярусами рамок и лучей (numberline-tiers, Р4). */
    private static final float TIER_STEP = 12f;
    /** Наибольший ярус (numberline-tiers, Р5). */
    private static final int MAX_TIER = 4;
    /** Ярус в конце строки рамки или луча: {@code , ярус 2}; запятая необязательна. */
    private static final Pattern TIER = Pattern.compile("^(.*?),?\\s+ярус\\s+(\\S+)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Color DOUBT = new Color(255, 230, 128);

    private static final Set<String> FILLED = Set.of("закрашена", "закрашенная");
    private static final Set<String> HOLLOW = Set.of("выколота", "выколотая");
    private static final Map<String, String> SIGNS = Map.of("+", "+", "-", "-", "−", "-", "–", "-");
    /** Слово-пропуск строки знаков: место интервала занято, знака нет. */
    private static final Set<String> BLANKS = Set.of("_", "·");

    private final List<Point> points;
    private final List<Sign> signs;
    private final boolean signsDoubtful;
    private final List<Hatch> hatches;
    private final List<Bracket> brackets;
    private final Label variable;
    private final boolean variableDoubtful;

    private NumberLine(List<Point> points, List<Sign> signs, boolean signsDoubtful, List<Hatch> hatches,
                       List<Bracket> brackets, Label variable, boolean variableDoubtful) {
        this.points = points;
        this.signs = signs;
        this.signsDoubtful = signsDoubtful;
        this.hatches = hatches;
        this.brackets = brackets;
        this.variable = variable;
        this.variableDoubtful = variableDoubtful;
    }

    private record Label(String latex, TeXIcon icon) {

        float width() {
            return icon.getIconWidth();
        }

        float height() {
            return icon.getIconHeight();
        }
    }

    private record Point(Label label, boolean filled, boolean doubtful) {
    }

    /** Знак над интервалом; {@code label == null} — пропуск, над интервалом пусто. */
    private record Sign(Label label) {

        static final Sign BLANK = new Sign(null);

        boolean blank() {
            return label == null;
        }
    }

    /**
     * Штриховка между точками {@code from} и {@code to}; {@code -1} — от левого
     * конца прямой, {@code points.size()} — до правого.
     */
    private record Hatch(int from, int to, boolean doubtful) {
    }

    /** Штриховка до разрешения меток: метки и строка, на которую сослаться в отказе. */
    private record PendingHatch(String from, String to, int line, boolean doubtful) {
    }

    /**
     * Рамка или луч на ярусе {@code tier} (с единицы, снизу вверх) — условие
     * системы (numberline-tiers). Границы — как у {@link Hatch}: {@code -1} —
     * луч от левого края, {@code points.size()} — луч до правого конца;
     * у рамки обе границы — точки.
     */
    private record Bracket(int from, int to, int tier, boolean doubtful) {
    }

    /** Рамка или луч до разрешения меток. */
    private record PendingBracket(String word, String from, String to, int tier, int line, boolean doubtful) {
    }

    /**
     * Разбирает строки блока между оградами.
     *
     * @param body      строки блока без оград
     * @param fenceLine номер строки текста с открывающей оградой (с единицы)
     * @throws IllegalArgumentException запись не разбирается; текст называет строку
     */
    static NumberLine parse(List<String> body, int fenceLine) {
        List<Point> points = new ArrayList<>();
        Map<String, Integer> indexByLabel = new HashMap<>();
        List<Sign> signs = null;
        int signsLine = 0;
        boolean signsDoubtful = false;
        List<PendingHatch> pending = new ArrayList<>();
        List<PendingBracket> pendingBrackets = new ArrayList<>();
        Label variable = null;
        boolean variableDoubtful = false;

        for (int index = 0; index < body.size(); index++) {
            int line = fenceLine + 1 + index;
            String raw = body.get(index);
            boolean doubtful = raw.indexOf(DoubtMarks.OPEN) >= 0 || raw.indexOf(DoubtMarks.CLOSE) >= 0;
            String text = DoubtMarks.strip(raw).strip();
            if (text.isEmpty()) {
                continue;
            }
            String[] head = text.split("\\s+", 2);
            String word = head[0].toLowerCase(Locale.ROOT);
            String rest = head.length > 1 ? head[1].strip() : "";
            switch (word) {
                case "точка" -> {
                    Point point = point(rest, line, doubtful);
                    if (indexByLabel.putIfAbsent(point.label().latex(), points.size()) != null) {
                        throw refusal(line, "точка «" + point.label().latex()
                                + "» уже есть на прямой; у двух точек одна метка — штриховка неоднозначна");
                    }
                    points.add(point);
                }
                case "знаки" -> {
                    if (signs != null) {
                        throw refusal(line, "строка знаков уже была, строка " + signsLine);
                    }
                    signs = signs(rest, line);
                    signsLine = line;
                    signsDoubtful = doubtful;
                }
                case "штриховка" -> pending.add(hatch(rest, line, doubtful));
                case "рамка", "луч" -> pendingBrackets.add(bracket(word, rest, line, doubtful));
                case "переменная" -> {
                    if (variable != null) {
                        throw refusal(line, "переменная уже названа");
                    }
                    if (rest.isEmpty()) {
                        throw refusal(line, "переменная без имени: «переменная x»");
                    }
                    variable = label(rest, line);
                    variableDoubtful = doubtful;
                }
                default -> throw refusal(line, "неизвестное слово «" + head[0]
                        + "»: строка блока numberline начинается словом точка, знаки, штриховка, рамка, луч или переменная");
            }
        }

        if (points.isEmpty()) {
            throw refusal(fenceLine, "в блоке numberline нет ни одной точки");
        }
        if (signs != null && signs.size() != points.size() + 1) {
            throw refusal(signsLine, "знаков " + signs.size() + ", а при " + points.size()
                    + " точках их должно быть " + (points.size() + 1) + " — по знаку на интервал");
        }
        List<Hatch> hatches = new ArrayList<>();
        for (PendingHatch hatch : pending) {
            int from = hatch.from() == null ? -1 : pointIndex(indexByLabel, hatch.from(), hatch.line());
            int to = hatch.to() == null ? points.size() : pointIndex(indexByLabel, hatch.to(), hatch.line());
            if (from >= to) {
                throw refusal(hatch.line(), "штриховка идёт от правой точки к левой: точки стоят в порядке строк");
            }
            hatches.add(new Hatch(from, to, hatch.doubtful()));
        }
        List<Bracket> brackets = new ArrayList<>();
        for (PendingBracket bracket : pendingBrackets) {
            int from = bracket.from() == null ? -1 : pointIndex(indexByLabel, bracket.from(), bracket.line());
            int to = bracket.to() == null ? points.size() : pointIndex(indexByLabel, bracket.to(), bracket.line());
            if (from >= to) {
                throw refusal(bracket.line(), bracket.word() + " идёт от правой точки к левой: точки стоят в порядке строк");
            }
            brackets.add(new Bracket(from, to, bracket.tier(), bracket.doubtful()));
        }
        return new NumberLine(List.copyOf(points), signs == null ? List.of() : List.copyOf(signs), signsDoubtful,
                List.copyOf(hatches), List.copyOf(brackets), variable == null ? label("x", fenceLine) : variable, variableDoubtful);
    }

    private static Point point(String rest, int line, boolean doubtful) {
        int last = rest.lastIndexOf(' ');
        String kind = (last < 0 ? rest : rest.substring(last + 1)).toLowerCase(Locale.ROOT);
        boolean filled = FILLED.contains(kind);
        if (!filled && !HOLLOW.contains(kind)) {
            throw refusal(line, "у точки нет вида: строка кончается словом «закрашена» или «выколота»");
        }
        String latex = last < 0 ? "" : rest.substring(0, last).strip();
        if (latex.isEmpty()) {
            throw refusal(line, "точка без метки: «точка -3 закрашена»");
        }
        return new Point(label(latex, line), filled, doubtful);
    }

    private static List<Sign> signs(String rest, int line) {
        if (rest.isEmpty()) {
            throw refusal(line, "строка знаков пуста: «знаки + - +»");
        }
        List<Sign> signs = new ArrayList<>();
        for (String token : rest.split("\\s+")) {
            if (BLANKS.contains(token)) {
                signs.add(Sign.BLANK);
                continue;
            }
            String sign = SIGNS.get(token);
            if (sign == null) {
                throw refusal(line, "знак «" + token
                        + "» — не +, не − и не пропуск _; знаки пишутся через пробел");
            }
            signs.add(new Sign(label(sign, line)));
        }
        return signs;
    }

    private static PendingHatch hatch(String rest, int line, boolean doubtful) {
        String[] bounds = bounds(rest);
        if (bounds[0] == null && bounds[1] == null) {
            throw refusal(line, "штриховка без границ: «штриховка от -3 до 1», «штриховка от 1» или «штриховка до -3»");
        }
        return new PendingHatch(bounds[0], bounds[1], line, doubtful);
    }

    /**
     * Границы {@code от A до B}, {@code от A}, {@code до B}: метки как написаны,
     * {@code null} — границы нет или она пуста.
     */
    private static String[] bounds(String rest) {
        String lower = rest.toLowerCase(Locale.ROOT);
        String from = null;
        String to = null;
        if (lower.startsWith("от ")) {
            String after = rest.substring(3).strip();
            int until = after.toLowerCase(Locale.ROOT).indexOf(" до ");
            if (until < 0) {
                from = after;
            } else {
                from = after.substring(0, until).strip();
                to = after.substring(until + 4).strip();
            }
        } else if (lower.startsWith("до ")) {
            to = rest.substring(3).strip();
        }
        return new String[] {from == null || from.isEmpty() ? null : from, to == null || to.isEmpty() ? null : to};
    }

    /**
     * Строка рамки или луча: границы, затем {@code , ярус N} в конце строки —
     * метка сама может содержать запятую, поэтому ярус ищется только с конца
     * (numberline-tiers, Р2, Р5).
     */
    private static PendingBracket bracket(String word, String rest, int line, boolean doubtful) {
        boolean frame = word.equals("рамка");
        String sample = frame ? "«рамка от -3 до 1, ярус 1»" : "«луч от 1, ярус 1» или «луч до -3, ярус 1»";
        Matcher matcher = TIER.matcher(rest);
        if (!matcher.matches()) {
            throw refusal(line, "у " + (frame ? "рамки" : "луча") + " нет яруса: " + sample);
        }
        int tier;
        try {
            tier = Integer.parseInt(matcher.group(2));
        } catch (NumberFormatException notNumber) {
            tier = 0;
        }
        if (tier < 1 || tier > MAX_TIER) {
            throw refusal(line, "ярус «" + matcher.group(2) + "» — не число от 1 до " + MAX_TIER
                    + "; ярусы считаются снизу вверх");
        }
        String[] bounds = bounds(matcher.group(1).strip());
        if (frame && (bounds[0] == null || bounds[1] == null)) {
            throw refusal(line, "у рамки две границы: " + sample);
        }
        if (!frame && (bounds[0] == null) == (bounds[1] == null)) {
            throw refusal(line, "у луча одна граница: " + sample + "; отрезок с двумя концами — рамка");
        }
        return new PendingBracket(word, bounds[0], bounds[1], tier, line, doubtful);
    }

    private static int pointIndex(Map<String, Integer> indexByLabel, String label, int line) {
        Integer index = indexByLabel.get(label);
        if (index == null) {
            throw refusal(line, "точки «" + label + "» нет на прямой; штриховка, рамка и луч ссылаются на метку точки, как она написана");
        }
        return index;
    }

    private static Label label(String latex, int line) {
        try {
            TeXIcon icon = new TeXFormula(latex).createTeXIcon(TeXConstants.STYLE_TEXT, SIZE_PX);
            return new Label(latex, icon);
        } catch (JMathTeXException failure) {
            throw refusal(line, "метка «" + latex + "» не отрисовывается: " + failure.getMessage());
        }
    }

    private static IllegalArgumentException refusal(int line, String reason) {
        return new IllegalArgumentException("Строка " + line + ": " + reason);
    }

    // ---------------------------------------------------------------- рисунок

    private float step() {
        float widest = 0;
        for (Point point : points) {
            widest = Math.max(widest, point.label().width());
        }
        for (Sign sign : signs) {
            if (!sign.blank()) {
                widest = Math.max(widest, sign.label().width());
            }
        }
        float wanted = Math.max(STEP, widest + 12);
        if (points.size() > 1) {
            float room = (MAX_WIDTH - 2 * MARGIN) / (points.size() - 1);
            wanted = Math.min(wanted, Math.max(room, MIN_STEP));
        }
        return wanted;
    }

    /**
     * Номера интервалов (с нуля, слева направо), над которыми стоит знак;
     * пропуск и отсутствие строки знаков номера не дают.
     */
    List<Integer> signedIntervals() {
        List<Integer> signed = new ArrayList<>();
        for (int index = 0; index < signs.size(); index++) {
            if (!signs.get(index).blank()) {
                signed.add(index);
            }
        }
        return signed;
    }

    /** Ширина рисунка в пикселях CSS. */
    float width() {
        return 2 * MARGIN + (points.size() - 1) * step();
    }

    private float signsHeight() {
        float tallest = 0;
        for (Sign sign : signs) {
            if (!sign.blank()) {
                tallest = Math.max(tallest, sign.label().height());
            }
        }
        return tallest;
    }

    private float labelsHeight() {
        float tallest = variable.height();
        for (Point point : points) {
            tallest = Math.max(tallest, point.label().height());
        }
        return tallest;
    }

    private float axis() {
        return GAP + signsHeight() + GAP + HATCH_BAND + tiersAbove() + 2;
    }

    /** Наибольший занятый ярус; {@code 0} — рамок и лучей нет. */
    private int topTier() {
        int top = 0;
        for (Bracket bracket : brackets) {
            top = Math.max(top, bracket.tier());
        }
        return top;
    }

    /** Насколько ярусы выше первого поднимают рисунок над полосой штриховки. */
    private float tiersAbove() {
        return topTier() > 1 ? (topTier() - 1) * TIER_STEP : 0;
    }

    /**
     * Высота яруса над осью: ярус 1 — на верхнем краю полосы штриховки,
     * следующие выше через {@link #TIER_STEP} (numberline-tiers, Р4).
     */
    static float tierRise(int tier) {
        return HATCH_BAND + (tier - 1) * TIER_STEP;
    }

    /** Высота верхнего края полосы штриховки над осью. */
    static float hatchRise() {
        return HATCH_BAND;
    }

    /** Ярусы рамок и лучей в порядке строк — для проверки записи. */
    List<Integer> bracketTiers() {
        List<Integer> tiers = new ArrayList<>();
        for (Bracket bracket : brackets) {
            tiers.add(bracket.tier());
        }
        return tiers;
    }

    /** Высота рисунка в пикселях CSS. */
    float height() {
        return axis() + RADIUS + GAP + labelsHeight() + GAP;
    }

    private float x(int index) {
        if (index < 0) {
            return 2;
        }
        if (index >= points.size()) {
            return width() - 2;
        }
        return MARGIN + index * step();
    }

    /**
     * Рисует прямую в одностраничный PDF размером рисунка.
     *
     * @param highlight подложка под сомнительными элементами — только у черновика
     */
    byte[] pdf(boolean highlight) {
        return ProblemTextRendering.drawing(width(), height(), graphics -> paint(graphics, highlight));
    }

    private void paint(Graphics2D g, boolean highlight) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float axis = axis();
        float end = width() - 2;
        float labelsTop = axis + RADIUS + GAP;

        if (highlight) {
            paintDoubts(g, axis, labelsTop);
        }

        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(0.8f));
        for (Hatch hatch : hatches) {
            float left = x(hatch.from());
            float right = hatch.to() >= points.size() ? end - ARROW : x(hatch.to());
            Shape clip = g.getClip();
            g.clip(new Rectangle2D.Float(left, axis - HATCH_BAND - 1, right - left, HATCH_BAND + 1));
            for (float at = left - HATCH_BAND; at < right; at += HATCH_STEP) {
                g.draw(new Line2D.Float(at, axis, at + HATCH_BAND, axis - HATCH_BAND));
            }
            g.setClip(clip);
        }

        g.setStroke(new BasicStroke(1f));
        g.draw(new Line2D.Float(2, axis, end - ARROW + 1, axis));
        Path2D.Float arrow = new Path2D.Float();
        arrow.moveTo(end, axis);
        arrow.lineTo(end - ARROW, axis - 3);
        arrow.lineTo(end - ARROW, axis + 3);
        arrow.closePath();
        g.fill(arrow);

        for (Bracket bracket : brackets) {
            float top = axis - tierRise(bracket.tier());
            float left = x(bracket.from());
            float right = bracket.to() >= points.size() ? end - ARROW : x(bracket.to());
            g.draw(new Line2D.Float(left, top, right, top));
            if (bracket.from() >= 0) {
                g.draw(new Line2D.Float(left, axis, left, top));
            }
            if (bracket.to() < points.size()) {
                g.draw(new Line2D.Float(right, axis, right, top));
            }
        }

        for (int index = 0; index < signs.size(); index++) {
            if (signs.get(index).blank()) {
                continue;
            }
            Label sign = signs.get(index).label();
            float left = index == 0 ? 2 : x(index - 1);
            float right = index == points.size() ? end - ARROW : x(index);
            paintLabel(g, sign, (left + right) / 2 - sign.width() / 2, GAP);
        }

        for (int index = 0; index < points.size(); index++) {
            Point point = points.get(index);
            float centre = x(index);
            Ellipse2D.Float dot = new Ellipse2D.Float(centre - RADIUS, axis - RADIUS, 2 * RADIUS, 2 * RADIUS);
            g.setColor(point.filled() ? Color.BLACK : Color.WHITE);
            g.fill(dot);
            g.setColor(Color.BLACK);
            g.draw(dot);
            paintLabel(g, point.label(), centre - point.label().width() / 2, labelsTop);
        }

        paintLabel(g, variable, end - variable.width(), labelsTop);
    }

    private void paintDoubts(Graphics2D g, float axis, float labelsTop) {
        g.setColor(DOUBT);
        float end = width() - 2;
        if (signsDoubtful && !signs.isEmpty()) {
            g.fill(new Rectangle2D.Float(0, GAP - 2, width(), signsHeight() + 4));
        }
        for (Hatch hatch : hatches) {
            if (hatch.doubtful()) {
                float left = x(hatch.from());
                float right = hatch.to() >= points.size() ? end - ARROW : x(hatch.to());
                g.fill(new Rectangle2D.Float(left - 2, axis - HATCH_BAND - 3, right - left + 4, HATCH_BAND + 4));
            }
        }
        for (Bracket bracket : brackets) {
            if (bracket.doubtful()) {
                float top = axis - tierRise(bracket.tier());
                float left = x(bracket.from());
                float right = bracket.to() >= points.size() ? end - ARROW : x(bracket.to());
                g.fill(new Rectangle2D.Float(left - 3, top - 3, right - left + 6, axis - top + 3));
            }
        }
        for (int index = 0; index < points.size(); index++) {
            Point point = points.get(index);
            if (point.doubtful()) {
                float half = Math.max(point.label().width() / 2, RADIUS) + 3;
                g.fill(new Rectangle2D.Float(x(index) - half, axis - RADIUS - 3, 2 * half,
                        labelsTop - axis + RADIUS + 3 + point.label().height() + 2));
            }
        }
        if (variableDoubtful) {
            g.fill(new Rectangle2D.Float(end - variable.width() - 3, labelsTop - 2, variable.width() + 5,
                    variable.height() + 4));
        }
    }

    private static void paintLabel(Graphics2D g, Label label, float left, float top) {
        label.icon().setForeground(Color.BLACK);
        label.icon().paintIcon(null, g, Math.round(left), Math.round(top));
    }
}
