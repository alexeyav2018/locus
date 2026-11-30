package ru.locus.student;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import ru.locus.user.UserId;

/**
 * Левая панель Учеников (design.md tablet-student-mastery, Р1): отбор
 * в адресе и «Следующий Ученик» по порядку показа.
 */
class StudentPaneTest {

    private static final UserId OWNER = new UserId(1);

    private static Student student(long id) {
        return new Student(new StudentId(id), OWNER, "Ученик " + id, false);
    }

    @Test
    void activeQueryLeavesTheAddressAsIs() {
        assertThat(StudentQuery.none().link("/students/5")).isEqualTo("/students/5");
    }

    @Test
    void withdrawnQueryIsCarriedBeforeTheAnchor() {
        assertThat(new StudentQuery(true).link("/students/5#name"))
                .isEqualTo("/students/5?withdrawn=true#name");
        assertThat(new StudentQuery(true).link("/mastery?student=5"))
                .isEqualTo("/mastery?student=5&withdrawn=true");
    }

    @Test
    void nextIsTheFollowingStudentOfTheList() {
        StudentPane pane = new StudentPane(List.of(student(3), student(1), student(7)), StudentQuery.none());

        assertThat(pane.next(new StudentId(3))).contains(student(1));
        assertThat(pane.next(new StudentId(1))).contains(student(7));
    }

    @Test
    void lastStudentAndStudentOutsideTheListHaveNoNext() {
        StudentPane pane = new StudentPane(List.of(student(3), student(1)), StudentQuery.none());

        assertThat(pane.next(new StudentId(1))).isEmpty();
        assertThat(pane.next(new StudentId(9))).isEmpty();
        assertThat(pane.nextOrNull(new StudentId(9))).isNull();
    }
}
