package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Данные шапки для возврата и раскрытия блоков (ADR-0042): разбор адреса
 * отклонённого действия и выбор адреса «назад».
 */
class ShellAdviceTest {

    private static ShellAdvice.Shell shell(String back, String here, String posted) {
        return new ShellAdvice.Shell("teacher", false, true, "students", "personal", back, here, posted,
                java.util.Map.of());
    }

    /**
     * Область экрана — по адресу (scope-color-heading, Р1): вычитка Черновиков
     * лежит под Задачами, но личная; экраны без единой области — без класса.
     */
    @Test
    void screenAreaFollowsTheAddress() {
        assertThat(ShellAdvice.areaOf("/problems")).isEqualTo("shared");
        assertThat(ShellAdvice.areaOf("/problems/12")).isEqualTo("shared");
        assertThat(ShellAdvice.areaOf("/taxonomy")).isEqualTo("shared");
        assertThat(ShellAdvice.areaOf("/theory/3")).isEqualTo("shared");
        assertThat(ShellAdvice.areaOf("/dictionaries")).isEqualTo("shared");
        assertThat(ShellAdvice.areaOf("/problems/intake")).isEqualTo("personal");
        assertThat(ShellAdvice.areaOf("/problems/intake/5")).isEqualTo("personal");
        assertThat(ShellAdvice.areaOf("/students/1")).isEqualTo("personal");
        assertThat(ShellAdvice.areaOf("/mastery")).isEqualTo("personal");
        assertThat(ShellAdvice.areaOf("/works")).isEqualTo("personal");
        assertThat(ShellAdvice.areaOf("/assignments/new")).isEqualTo("personal");
        assertThat(ShellAdvice.areaOf("/assistant")).isEqualTo("personal");
        assertThat(ShellAdvice.areaOf("/")).isNull();
        assertThat(ShellAdvice.areaOf("/go")).isNull();
        assertThat(ShellAdvice.areaOf("/users")).isNull();
        assertThat(ShellAdvice.areaOf("/password")).isNull();
        assertThat(shell(null, null, null).areaClass()).isEqualTo("area--personal");
        assertThat(new ShellAdvice.Shell("admin", true, false, "home", null, null, null, null, java.util.Map.of())
                .areaClass()).isNull();
    }

    @Test
    void backGoesToTheGivenAddressOrToTheDefault() {
        assertThat(shell("/problems?part=FIRST", null, null).backOr("/problems"))
                .isEqualTo("/problems?part=FIRST");
        assertThat(shell(null, null, null).backOr("/problems")).isEqualTo("/problems");
    }

    @Test
    void blockOpensOnlyForTheRefusedAction() {
        ShellAdvice.Shell refused = shell(null, null, "/taxonomy/7/name");

        assertThat(refused.opened("/name")).isTrue();
        assertThat(refused.opened("/parent", "/name")).isTrue();
        assertThat(refused.opened("/parent")).isFalse();
        assertThat(refused.opened("/deletion", "/distribution")).isFalse();
    }

    @Test
    void buildKeepsWhatIsKnownAndDropsWhatIsBlank() {
        assertThat(new ShellAdvice.Build("1.0.0", "a1b2c3d")).isEqualTo(new ShellAdvice.Build("1.0.0", "a1b2c3d"));
        assertThat(new ShellAdvice.Build("1.0.0", null).commit()).isNull();
        assertThat(new ShellAdvice.Build("1.0.0", "  ").commit()).isNull();
        assertThat(new ShellAdvice.Build(null, null).version()).isNull();
    }

    @Test
    void nothingOpensWithoutARefusal() {
        assertThat(shell(null, "/taxonomy?node=7", null).opened("/name", "/parent")).isFalse();
    }

    @Test
    void studentsRailItemStaysCurrentOnMastery() {
        ShellAdvice.Shell shell = shell(null, null, null);

        assertThat(shell.alias("home", "/")).isNull();
        assertThat(shell.alias("groups", "/groups")).isEqualTo("/groups/* /groups?*");
        assertThat(shell.alias("students", "/students")).contains("/students/*", "/mastery?*");
        assertThat(shell.workspace("students")).isTrue();
        assertThat(shell.workspace("groups")).isTrue();
        assertThat(shell.workspace("problems")).as("поиск — на каркасе (tablet-search-issue)").isTrue();
    }

    /** Строка перехода — раздел рабочего места (command-palette, Р1): полоса подменяет только основную область. */
    @Test
    void theJumpLineIsAWorkspaceSection() {
        ShellAdvice.Shell shell = shell(null, null, null);

        assertThat(shell.workspace("go")).isTrue();
        assertThat(shell.alias("go", "/go")).isEqualTo("/go/* /go?*");
    }
}
