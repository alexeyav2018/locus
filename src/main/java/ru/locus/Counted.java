package ru.locus;

/**
 * Число со словом в нужной форме по-русски: 1 Тема, 2 Темы, 5 Тем, 11 Тем,
 * 21 Тема. Общий для экранов, называющих, сколько чего: строка «Без отметок»
 * Владения и подтверждение удаления Разговора.
 */
public final class Counted {

    private Counted() {
    }

    /**
     * @param one  форма при 1, 21, 101
     * @param few  форма при 2–4, 22–24
     * @param many форма при 0, 5–20, 25–30, 11–14 в любой сотне
     */
    public static String of(int count, String one, String few, String many) {
        int lastTwo = count % 100;
        int last = count % 10;
        String word;
        if (lastTwo >= 11 && lastTwo <= 14) {
            word = many;
        } else if (last == 1) {
            word = one;
        } else if (last >= 2 && last <= 4) {
            word = few;
        } else {
            word = many;
        }
        return count + " " + word;
    }
}
