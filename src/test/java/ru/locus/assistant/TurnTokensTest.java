package ru.locus.assistant;

import org.junit.jupiter.api.Test;
import ru.locus.TestClock;
import ru.locus.user.UserId;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Токен Реплики живёт от выпуска до отзыва или истечения, и только
 * в памяти (ADR-0057). Часы — {@link TestClock} напрямую, без Spring:
 * хранилищу поднятый контекст не нужен.
 */
class TurnTokensTest {

    private final TestClock clock = new TestClock(java.time.ZoneId.of("Europe/Moscow"));
    private final TurnTokens tokens = new TurnTokens(clock);
    private final UserId teacher = new UserId(7);
    private final AssistantConversationId conversation = new AssistantConversationId(70);

    @Test
    void issuedTokenResolvesToItsUser() {
        TurnToken token = tokens.issue(teacher, conversation, Duration.ofMinutes(5));

        assertThat(tokens.resolve(token.value())).contains(new TurnTokens.Grant(teacher, conversation));
    }

    @Test
    void everyTokenIsItsOwn() {
        UserId other = new UserId(8);
        TurnToken first = tokens.issue(teacher, conversation, Duration.ofMinutes(5));
        TurnToken second = tokens.issue(other, conversation, Duration.ofMinutes(5));

        assertThat(first.value()).isNotEqualTo(second.value());
        assertThat(tokens.resolve(first.value())).contains(new TurnTokens.Grant(teacher, conversation));
        assertThat(tokens.resolve(second.value())).contains(new TurnTokens.Grant(other, conversation));
    }

    @Test
    void revokedTokenResolvesToNothing() {
        TurnToken token = tokens.issue(teacher, conversation, Duration.ofMinutes(5));
        tokens.revoke(token);

        assertThat(tokens.resolve(token.value())).isEmpty();
    }

    @Test
    void expiredTokenResolvesToNothingAndIsForgotten() {
        TurnToken token = tokens.issue(teacher, conversation, Duration.ofMinutes(1));
        clock.shift(Duration.ofMinutes(2));

        assertThat(tokens.resolve(token.value())).isEmpty();

        clock.reset();
        assertThat(tokens.resolve(token.value()))
                .as("истёкший удалён при разрешении, а не ожил с возвратом часов")
                .isEmpty();
    }

    @Test
    void unknownTokenResolvesToNothing() {
        assertThat(tokens.resolve("нет-такого")).isEmpty();
        assertThat(tokens.resolve(null)).isEmpty();
        tokens.revoke(new TurnToken("нет-такого"));
    }

    @Test
    void tokenDoesNotRevealItsValue() {
        TurnToken token = tokens.issue(teacher, conversation, Duration.ofMinutes(5));

        assertThat(token.toString()).doesNotContain(token.value());
        assertThatThrownBy(() -> new TurnToken(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lifetimeMustBePositive() {
        assertThatThrownBy(() -> tokens.issue(teacher, conversation, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> tokens.issue(teacher, conversation, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> tokens.issue(null, conversation, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> tokens.issue(teacher, null, Duration.ofMinutes(1)))
                .as("токен без Разговора не выпускается")
                .isInstanceOf(IllegalArgumentException.class);
    }
}
