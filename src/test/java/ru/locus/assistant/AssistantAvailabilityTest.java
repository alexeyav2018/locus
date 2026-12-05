package ru.locus.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * Спека {@code assistant-tools}, «Помощник без команды недоступен
 * с причиной»; design.md agent-runner, Р6, Р10. Чистая проверка, без Spring:
 * команда — тест-двойник либо свой сценарий во временной папке.
 */
class AssistantAvailabilityTest {

    private static final String DOUBLE = Path.of("src/test/resources/assistant/claude-double")
            .toAbsolutePath().toString();
    private static final String PINNED = "2.1.309";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final AgentEnvironment WITH_API_KEY = environment(Map.of(AgentEnvironment.API_KEY, "ключ"));

    @TempDir
    Path folder;

    /** Сценарий «Нет команды». */
    @Test
    void missingCommandIsNamed() {
        String missing = folder.resolve("no-such-claude").toString();

        AssistantAvailability availability = AssistantAvailability.check(missing, PINNED, TIMEOUT, WITH_API_KEY);

        assertThat(availability.available()).isFalse();
        assertThat(availability.cause()).contains("команда Claude Code не найдена").contains(missing);
    }

    /** Сценарий «Чужая версия»: причина называет обе. */
    @Test
    void foreignVersionNamesBoth() throws Exception {
        Path other = folder.resolve("claude");
        Files.writeString(other, "#!/usr/bin/env bash\necho '2.0.1 (Claude Code)'\n");
        Files.setPosixFilePermissions(other, PosixFilePermissions.fromString("rwx------"));

        AssistantAvailability availability = AssistantAvailability.check(other.toString(), PINNED, TIMEOUT, WITH_API_KEY);

        assertThat(availability.available()).isFalse();
        assertThat(availability.version()).isEqualTo("2.0.1");
        assertThat(availability.cause()).contains("2.0.1").contains(PINNED);
    }

    /** Сценарий «Нет ключа»: причина называет обе переменные. */
    @Test
    void missingKeyNamesBothVariables() {
        AssistantAvailability availability = AssistantAvailability.check(DOUBLE, PINNED, TIMEOUT, environment(Map.of()));

        assertThat(availability.available()).isFalse();
        assertThat(availability.cause())
                .contains(AgentEnvironment.API_KEY)
                .contains(AgentEnvironment.OAUTH_TOKEN);
    }

    /** Сценарий «Всё на месте» — и с ключом API, и с токеном подписки (Р6). */
    @Test
    void pinnedVersionWithEitherKeyIsAvailable() {
        AssistantAvailability byApiKey = AssistantAvailability.check(DOUBLE, PINNED, TIMEOUT, WITH_API_KEY);
        AssistantAvailability bySubscription = AssistantAvailability.check(DOUBLE, PINNED, TIMEOUT,
                environment(Map.of(AgentEnvironment.OAUTH_TOKEN, "токен")));

        assertThat(byApiKey.available()).isTrue();
        assertThat(byApiKey.version()).isEqualTo(PINNED);
        assertThat(byApiKey.cause()).isNull();
        assertThat(bySubscription.available()).isTrue();
    }

    /**
     * Сценарий «Медленная команда в пределе»: двойник отвечает дольше прежних
     * 10 с, предел — умолчание настроек, как их связывает Spring (Р5).
     */
    @Test
    void slowCommandWithinDefaultLimitIsAvailable() throws Exception {
        Path slow = script("sleep 11\necho '" + PINNED + " (Claude Code)'");
        AgentProperties defaults = new Binder(new MapConfigurationPropertySource(Map.of()))
                .bindOrCreate("locus.agent", AgentProperties.class);

        AssistantAvailability availability = AssistantAvailability.check(slow.toString(), PINNED,
                defaults.versionTimeout(), WITH_API_KEY);

        assertThat(defaults.versionTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(availability.available()).as(availability.cause()).isTrue();
    }

    /** Сценарий «Команда не ответила в пределе»: причина называет предел. */
    @Test
    void commandBeyondTheLimitNamesIt() throws Exception {
        Path hung = script("sleep 5\necho '" + PINNED + "'");

        AssistantAvailability availability = AssistantAvailability.check(hung.toString(), PINNED,
                Duration.ofSeconds(1), WITH_API_KEY);

        assertThat(availability.available()).isFalse();
        assertThat(availability.cause()).contains("не ответила на --version за 1 с");
    }

    @Test
    void limitIsSpokenWithoutRounding() {
        assertThat(AssistantAvailability.spoken(Duration.ofSeconds(30))).isEqualTo("30 с");
        assertThat(AssistantAvailability.spoken(Duration.ofMillis(1500))).isEqualTo("1500 мс");
    }

    @Test
    void blankKeyIsNoKey() {
        AssistantAvailability availability = AssistantAvailability.check(DOUBLE, PINNED, TIMEOUT,
                environment(Map.of(AgentEnvironment.API_KEY, " ")));

        assertThat(availability.available()).isFalse();
    }

    private Path script(String body) throws Exception {
        Path command = folder.resolve("claude");
        Files.writeString(command, "#!/usr/bin/env bash\n" + body + "\n");
        Files.setPosixFilePermissions(command, PosixFilePermissions.fromString("rwx------"));
        return command;
    }

    /** Окружение с ключом и путём поиска команд: без PATH сценарию двойника не найти bash. */
    private static AgentEnvironment environment(Map<String, String> key) {
        Map<String, String> variables = new HashMap<>(key);
        variables.put("PATH", System.getenv("PATH"));
        return new AgentEnvironment(variables);
    }
}
