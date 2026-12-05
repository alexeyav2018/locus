package ru.locus;

import java.time.Clock;
import org.springframework.stereotype.Component;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.assistant.AssistantRepository;

/**
 * Разговоры с Помощником для тестов: черновики и файлы принадлежат Разговору,
 * а токен Реплики выпускается на него (ADR-0070), поэтому тесту инструментов
 * и черновиков нужен настоящий Разговор в базе — внешний ключ иначе
 * не примет ни черновика, ни файла.
 */
@Component
public class TestConversations {

    private final AssistantRepository repository;
    private final Clock clock;

    public TestConversations(AssistantRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Новый пустой Разговор учётной записи. */
    public AssistantConversationId of(TestAccounts.Account owner) {
        return repository.createConversation(owner.id(), clock.instant());
    }
}
