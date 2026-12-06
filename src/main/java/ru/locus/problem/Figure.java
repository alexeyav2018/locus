package ru.locus.problem;

/**
 * Рисунок из блока текста Задачи — числовая прямая или график
 * (figure-graph, design.md, Р3): размер в пикселях CSS и векторный PDF.
 */
interface Figure {

    /** Ширина рисунка в пикселях CSS. */
    float width();

    /** Высота рисунка в пикселях CSS. */
    float height();

    /**
     * Одностраничный PDF размером рисунка.
     *
     * @param highlight подложка под сомнительными элементами — только у черновика
     */
    byte[] pdf(boolean highlight);
}
