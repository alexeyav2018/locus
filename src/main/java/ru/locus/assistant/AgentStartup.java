package ru.locus.assistant;

import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Помощник при старте Локуса (design.md agent-runner, Р3, Р10): сначала
 * уборка — Реплики, оставшиеся в «работаю», становятся «прервано
 * перезапуском», их процессов больше нет; затем уборка Разговоров по сроку
 * (design.md conversation-owns-drafts, Р6); затем первая проверка доступности.
 * Образец — уборка черновиков сборки ({@code AssemblyDraftConfiguration}).
 *
 * <p>Старт не прерывается ни при каком итоге: без Помощника Локус работает.
 */
@Component
public class AgentStartup implements ApplicationRunner {

    /** Причина у Реплики, оборванной перезапуском. */
    static final String INTERRUPTED = "Локус перезапущен, пока Помощник отвечал";

    private static final Logger log = LoggerFactory.getLogger(AgentStartup.class);

    private final AssistantRepository repository;
    private final AvailabilityCheck availability;
    private final Clock clock;
    private final AssistantService assistant;

    public AgentStartup(AssistantRepository repository, AvailabilityCheck availability, Clock clock,
            AssistantService assistant) {
        this.repository = repository;
        this.availability = availability;
        this.clock = clock;
        this.assistant = assistant;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        int interrupted = repository.interruptRunning(INTERRUPTED, clock.instant());
        if (interrupted > 0) {
            log.info("Реплик Помощника, прерванных перезапуском: {}", interrupted);
        }
        int stale = assistant.sweepStale();
        if (stale > 0) {
            log.info("Разговоров Помощника, удалённых по сроку: {}", stale);
        }
        availability.current();
    }
}
