package ru.locus.mastery;

import ru.locus.taxonomy.TaxonomyNode;

import java.util.List;

/**
 * Узел дерева на экране Владения — узел рубрикатора с уже вычисленным
 * распределением его ячеек и собранным поддеревом (`mastery-views`).
 *
 * Сервис собирает полное дерево; экран показывает только узлы с суждением
 * в поддереве ({@link MasteryOverview#judgedTree()}), а скрытые называет
 * числом строкой «Без отметок» — иначе скрытый Раздел выглядел бы
 * отсутствующим в библиотеке (`mastery-judged-only`).
 */
public record MasteryBranch(TaxonomyNode node, Distribution distribution, List<MasteryBranch> children) {

    public MasteryBranch {
        if (node == null) {
            throw new IllegalArgumentException("У ветви владения должен быть узел рубрикатора");
        }
        if (distribution == null) {
            throw new IllegalArgumentException("У ветви владения должно быть распределение");
        }
        children = List.copyOf(children);
    }
}
