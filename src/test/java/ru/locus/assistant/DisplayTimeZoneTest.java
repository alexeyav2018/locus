package ru.locus.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.Addresses;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestClock;
import ru.locus.user.Role;

/**
 * Время показывается и «сегодня» считается в зоне настройки
 * {@code locus.time-zone}, а не в поясе JVM (спека {@code application-startup};
 * design.md display-time-zone, Р1, Р3).
 *
 * <p>Машина разработки стоит в московском поясе, и при нём тест ничего
 * не различил бы, поэтому на время метода пояс JVM по умолчанию — пражский,
 * как у стенда. Бин {@link Clock} построен на настройке до этого и смены
 * не замечает — это и проверяется.
 */
class DisplayTimeZoneTest extends IntegrationTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final ZoneId MOSCOW = ZoneId.of("Europe/Moscow");

    /** 16:10 по Москве, 14:10 по Праге. */
    private static final Instant AFTERNOON = Instant.parse("2026-12-05T13:10:30Z");

    @LocalServerPort
    private int port;

    @Autowired
    private AssistantRepository repository;
    @Autowired
    private AssistantService service;
    @Autowired
    private TestAccounts accounts;
    @Autowired
    private TestClock clock;

    private TimeZone jvmZone;

    @BeforeEach
    void serverInPrague() {
        jvmZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone(PRAGUE));
    }

    @AfterEach
    void restore() {
        TimeZone.setDefault(jvmZone);
        clock.reset();
        LoggedIn.nobody();
    }

    /** Сценарий «Время Реплики при другом поясе сервера». */
    @Test
    void turnTimeIsShownInTheConfiguredZone() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        AssistantConversationId conversation = repository.createConversation(teacher.id(), AFTERNOON);
        AssistantTurnId turn = repository.startTurn(teacher.id(), conversation, "ответ", AFTERNOON);
        repository.finishTurn(teacher.id(), turn,
                new TurnOutcome(TurnState.DONE, "готов ответ", null, null, null, null, AFTERNOON.plusSeconds(5)));
        Browser browser = new Browser(port);
        browser.logIn(teacher.login(), teacher.password());

        String body = browser.get(Addresses.ASSISTANT + "?conversation=" + conversation.value()).body();

        assertThat(body).as("время Реплики по Москве").contains(">16:10<")
                .as("прежний Разговор — тоже по Москве").contains("05.12.2026 16:10")
                .as("пражского времени нет").doesNotContain("14:10");
    }

    /** Сценарий «Граница суток по настройке». */
    @Test
    void todayEndsAtMidnightInTheConfiguredZone() {
        // 00:30 6 декабря по Москве — 22:30 5 декабря по Праге
        clock.shift(Duration.between(Instant.now(), Instant.parse("2026-12-05T21:30:00Z")));
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        // 23:50 5 декабря по Москве — вчера по Москве, но сегодня по Праге
        Instant lateEvening = Instant.parse("2026-12-05T20:50:00Z");
        AssistantConversationId conversation = repository.createConversation(teacher.id(), lateEvening);
        AssistantTurnId turn = repository.startTurn(teacher.id(), conversation, "ответ", lateEvening);
        repository.finishTurn(teacher.id(), turn,
                new TurnOutcome(TurnState.DONE, "готов ответ", null, null, null, null, lateEvening.plusSeconds(5)));
        LoggedIn.as(teacher);

        assertThat(clock.getZone()).isEqualTo(MOSCOW);
        assertThat(LocalDate.now(clock)).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(service.conversation(Optional.empty(), false))
                .as("вчерашний по Москве Разговор не сегодняшний").isEmpty();
    }
}
