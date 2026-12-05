package ru.locus;

import java.time.Clock;
import org.springframework.stereotype.Component;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.assistant.AssistantRepository;
import ru.locus.assistant.AssistantTurnId;
import ru.locus.assistant.TurnOutcome;
import ru.locus.assistant.TurnState;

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

    /** Новый Разговор учётной записи с одной завершённой Репликой этого запроса. */
    public AssistantConversationId withTurn(TestAccounts.Account owner, String prompt) {
        AssistantConversationId conversation = of(owner);
        AssistantTurnId turn = repository.startTurn(owner.id(), conversation, prompt, clock.instant());
        repository.finishTurn(owner.id(), turn,
                new TurnOutcome(TurnState.DONE, "готово", null, null, null, null, clock.instant()));
        return conversation;
    }
}
