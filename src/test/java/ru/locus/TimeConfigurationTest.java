package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;

/**
 * Часы приложения строятся в зоне настройки, а не в поясе JVM
 * (design.md display-time-zone, Р1, Р3).
 *
 * <p>Пояс JVM меняется <em>до</em> построения часов: системные часы
 * запоминают пояс при создании, и проверка после построения не отличила бы
 * их от настроенных на машине, стоящей в той же зоне, что и настройка.
 */
class TimeConfigurationTest {

    @Test
    void clockIgnoresTheJvmZone() {
        TimeZone jvmZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Prague"));
        try {
            Clock clock = new TimeConfiguration().clock(ZoneId.of("Europe/Moscow"));

            assertThat(clock.getZone()).isEqualTo(ZoneId.of("Europe/Moscow"));
        } finally {
            TimeZone.setDefault(jvmZone);
        }
    }
}
