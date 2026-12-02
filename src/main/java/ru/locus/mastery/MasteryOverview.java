package ru.locus.mastery;

import ru.locus.student.Student;

import java.util.ArrayList;
import java.util.List;

/**
 * Экран Владения одного Ученика целиком: дерево от корней, таблица
 * по Методу и перечень пробелов (`mastery-views`).
 *
 * <p>{@link #tree()} и {@link #methods()} — полные срезы, как их собрал
 * сервис; экран показывает отобранные {@link #judgedTree()} и {@link
 * #judgedMethods()} — только строки, где Учитель вынес суждение, —
 * и называет скрытое числом {@link #unjudged()} (`mastery-judged-only`,
 * design.md Р1–Р3). Распределения отобранных строк те же, что у полных.
 */
public record MasteryOverview(Student student,
                              List<MasteryBranch> tree,
                              List<MasteryOfMethodRow> methods,
                              List<Gap> gaps) {

    public MasteryOverview {
        if (student == null) {
            throw new IllegalArgumentException("У экрана владения должен быть Ученик");
        }
        tree = List.copyOf(tree);
        methods = List.copyOf(methods);
        gaps = List.copyOf(gaps);
    }

    /** Есть ли у Ученика хоть одно суждение — иначе экран говорит, что суждений пока нет. */
    public boolean hasJudgements() {
        return tree.stream().anyMatch(branch -> branch.distribution().judged() > 0);
    }

    /** Дерево без узлов, у которых в поддереве нет ни одной отметки. */
    public List<MasteryBranch> judgedTree() {
        return judged(tree);
    }

    /** Строки «По Методу» хотя бы с одной отметкой. */
    public List<MasteryOfMethodRow> judgedMethods() {
        return methods.stream().filter(row -> row.distribution().judged() > 0).toList();
    }

    /** Сколько Тем, Разделов и Методов скрыто отбором. */
    public Unjudged unjudged() {
        int[] counts = new int[2];
        countHidden(tree, counts);
        int hiddenMethods = (int) methods.stream().filter(row -> row.distribution().judged() == 0).count();
        return new Unjudged(counts[0], counts[1], hiddenMethods);
    }

    private static List<MasteryBranch> judged(List<MasteryBranch> branches) {
        List<MasteryBranch> kept = new ArrayList<>();
        for (MasteryBranch branch : branches) {
            if (branch.distribution().judged() > 0) {
                kept.add(new MasteryBranch(branch.node(), branch.distribution(), judged(branch.children())));
            }
        }
        return kept;
    }

    /** counts[0] — Темы, counts[1] — Разделы; узлы скрытого поддерева считаются все. */
    private static void countHidden(List<MasteryBranch> branches, int[] counts) {
        for (MasteryBranch branch : branches) {
            if (branch.distribution().judged() == 0) {
                if (branch.node().isTopic()) {
                    counts[0]++;
                } else {
                    counts[1]++;
                }
            }
            countHidden(branch.children(), counts);
        }
    }
}
