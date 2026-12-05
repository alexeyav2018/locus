package ru.locus.problem;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Черновики сборки: настройки и уборка при старте (ADR-0044, ADR-0070).
 *
 * Черновик формы Задачи перезапуск не переживает: незавершённая форма
 * перезапуска тоже не переживает. Файлы Разговоров и Черновики Задачи
 * переживают — они уходят вместе с Разговором (design.md
 * conversation-owns-drafts, Р7). Рабочая папка не должна копить файлы,
 * которым строки не досталось, — их уборка при старте сносит.
 */
@Configuration
@EnableConfigurationProperties(AssemblyDraftProperties.class)
public class AssemblyDraftConfiguration {

    @Bean
    public ApplicationRunner assemblyDraftsClearedOnStartup(AssemblyDraftService drafts) {
        return arguments -> drafts.clearOnStartup();
    }
}
