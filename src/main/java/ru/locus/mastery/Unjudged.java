package ru.locus.mastery;

import java.util.ArrayList;
import java.util.List;

/**
 * Скрытое на экране Владения: сколько Тем, Разделов и Методов не показано,
 * потому что суждения на них нет (`mastery-judged-only`, design.md Р3).
 * Скрытое не молчит — экран называет его числом строкой «Без отметок: …»,
 * иначе пропавшие строки выглядели бы пропавшими из библиотеки.
 *
 * @param topics   Темы без единой отметки, в том числе без ячеек
 * @param sections Разделы без единой отметки в поддереве
 * @param methods  Методы с ячейками, но без единой отметки
 */
public record Unjudged(int topics, int sections, int methods) {

    public Unjudged {
        if (topics < 0 || sections < 0 || methods < 0) {
            throw new IllegalArgumentException("Число скрытых строк не может быть отрицательным");
        }
    }

    /** Строка под деревом: «Без отметок: 4 Темы, 1 Раздел»; пустая, если скрытого нет. */
    public String treeLine() {
        List<String> parts = new ArrayList<>();
        if (topics > 0) {
            parts.add(counted(topics, "Тема", "Темы", "Тем"));
        }
        if (sections > 0) {
            parts.add(counted(sections, "Раздел", "Раздела", "Разделов"));
        }
        return parts.isEmpty() ? "" : "Без отметок: " + String.join(", ", parts);
    }

    /** Строка под таблицей Методов: «Без отметок: 3 Метода»; пустая, если скрытого нет. */
    public String methodLine() {
        return methods == 0 ? "" : "Без отметок: " + counted(methods, "Метод", "Метода", "Методов");
    }

    /** Число со словом в нужной форме: 1 Тема, 2 Темы, 5 Тем, 11 Тем, 21 Тема. */
    static String counted(int count, String one, String few, String many) {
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
