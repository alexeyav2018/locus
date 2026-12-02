package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Раздел полосы — раздел пришедшего (ADR-0068, design.md foreign-object-card,
 * Р1, Р3): раздел пути, хозяин по цепочке {@code from}, входы в раздел
 * и навигаторы.
 */
class SectionsTest {

    private static String from(String address) {
        return "from=" + URLEncoder.encode(address, StandardCharsets.UTF_8);
    }

    private static String at(String path, String query) {
        return path + "?" + query;
    }

    @Test
    void sectionFollowsThePath() {
        assertThat(Sections.of("/", null)).isEqualTo("home");
        assertThat(Sections.of("/go", null)).isEqualTo("go");
        assertThat(Sections.of("/taxonomy", null)).isEqualTo("taxonomy");
        assertThat(Sections.of("/theory/3", null)).isEqualTo("taxonomy");
        assertThat(Sections.of("/problems/12", null)).isEqualTo("problems");
        assertThat(Sections.of("/dictionaries", null)).isEqualTo("dictionaries");
        assertThat(Sections.of("/students/1", null)).isEqualTo("students");
        assertThat(Sections.of("/mastery", "student=1")).isEqualTo("students");
        assertThat(Sections.of("/works", "student=1")).isEqualTo("students");
        assertThat(Sections.of("/works", "assignment=4")).isEqualTo("assignments");
        assertThat(Sections.of("/groups/2", null)).isEqualTo("groups");
        assertThat(Sections.of("/assignments/9", null)).isEqualTo("assignments");
        assertThat(Sections.of("/warmups/9", null)).isEqualTo("warmups");
        assertThat(Sections.of("/schedule/lessons/3", null)).isEqualTo("schedule");
        assertThat(Sections.of("/users", null)).isEqualTo("users");
        assertThat(Sections.of("/assistant", null)).isEqualTo("assistant");
        assertThat(Sections.of("/file/7", null)).isEmpty();
    }

    @Test
    void withoutFromTheSectionIsTheOwn() {
        assertThat(Sections.host("/students/5", null)).isEqualTo("students");
        assertThat(Sections.isSolo("/students/5", null)).isFalse();
    }

    @Test
    void objectOpenedFromAnotherSectionStaysInIt() {
        String query = from("/groups/3");

        assertThat(Sections.host("/students/5", query)).isEqualTo("groups");
        assertThat(Sections.isSolo("/students/5", query)).isTrue();
        assertThat(Sections.host("/problems/12", from("/assignments/9?notSubmitted=true"))).isEqualTo("assignments");
    }

    @Test
    void fromOfTheSameSectionIsNotSolo() {
        String query = from("/students?withdrawn=true");

        assertThat(Sections.host("/students/5", query)).isEqualTo("students");
        assertThat(Sections.isSolo("/students/5", query)).isFalse();
    }

    /** Цепочка: Группа → Ученик → его Работы → экран приёма Задания. */
    @Test
    void theChainKeepsTheFirstSection() {
        String student = at("/students/5", from("/groups/3"));
        String works = at("/works", "student=5&" + from(student));

        assertThat(Sections.host("/works", "student=5&" + from(student))).isEqualTo("groups");
        assertThat(Sections.host("/works", "assignment=4&" + from(works))).isEqualTo("groups");
        assertThat(Sections.isSolo("/works", "assignment=4&" + from(works))).isTrue();
    }

    /** Цепочка внутри одного раздела, начатая с чужого: Задача из Задания и её решение. */
    @Test
    void theChainThroughTheOwnSectionKeepsTheHost() {
        String problem = at("/problems/12", from("/assignments/9"));

        assertThat(Sections.host("/problems/12/solution", from(problem))).isEqualTo("assignments");
    }

    @Test
    void sectionEntriesAreNeverSolo() {
        String query = from("/groups/3");

        assertThat(Sections.host("/students", query)).isEqualTo("students");
        assertThat(Sections.isSolo("/students", "withdrawn=true&" + query)).isFalse();
        assertThat(Sections.isSolo("/assignments", "student=5&" + from("/students/5"))).isFalse();
        assertThat(Sections.isSolo("/problems", "node=4&" + from("/mastery?student=5"))).isFalse();
        assertThat(Sections.isSolo("/groups", query)).isFalse();
        assertThat(Sections.isSolo("/warmups", query)).isFalse();
        assertThat(Sections.isSolo("/schedule", query)).isFalse();
        assertThat(Sections.isSolo("/taxonomy", query)).isFalse();
        assertThat(Sections.isSolo("/dictionaries", query)).isFalse();
    }

    @Test
    void homeAndJumpAreNavigators() {
        assertThat(Sections.host("/assignments/9", from("/"))).isEqualTo("assignments");
        assertThat(Sections.host("/problems/12", from("/go?q=12"))).isEqualTo("problems");
        assertThat(Sections.isSolo("/assignments/9", from("/"))).isFalse();
    }

    @Test
    void sectionsOffTheWorkspaceAreNotHosts() {
        assertThat(Sections.host("/problems/12", from("/assistant?conversation=2"))).isEqualTo("problems");
        assertThat(Sections.host("/problems/12", from("/users"))).isEqualTo("problems");
    }

    @Test
    void anUnsafeFromIsIgnored() {
        assertThat(Sections.host("/students/5", from("https://example.com/groups/3"))).isEqualTo("students");
        assertThat(Sections.host("/students/5", from("//example.com/groups/3"))).isEqualTo("students");
        assertThat(Sections.host("/students/5", "from=")).isEqualTo("students");
    }

    @Test
    void theRecursionStops() {
        String address = "/groups/3";
        for (int i = 0; i < 30; i++) {
            address = at("/students/" + i, "a=1&" + from(address));
        }
        // Предел ReturnTo отбрасывает слишком длинный возврат — раздел свой.
        assertThat(Sections.host("/students/99", from(address))).isIn("students", "groups");
    }
}
