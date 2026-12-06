package ru.locus.assistant;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ru.locus.user.UserId;

/**
 * Хранение Разговоров, Реплик и строк хода — репозиторий ЛИЧНОГО контура
 * (ADR-0054; design.md agent-runner, Р1, Р3).
 *
 * <p>У каждого публичного метода есть владелец {@link UserId}, и в каждом SQL
 * стоит {@code user_id} (ADR-0027): чужой Разговор и чужая Реплика неотличимы
 * от несуществующих — чтение отдаёт пусто, правка не трогает ни строки.
 * Привязать Реплику к чужому Разговору или строку хода к чужой Реплике нельзя
 * и в обход сервиса: ключи между таблицами составные, на {@code (id, user_id)}.
 *
 * <p>Исключение одно — {@link #interruptRunning}: уборка при старте класса
 * ADR-0036. После перезапуска процессов Помощника нет ни у кого, и каждая
 * Реплика в «работаю» помечается прерванной, чья бы она ни была; метод только
 * меняет состояние и наружу ничего не отдаёт. Перечислен поимённо
 * в {@code OwnerIsRequiredByAssistantTest}.
 */
@Repository
public class AssistantRepository {

    private static final String TURN_COLUMNS = """
            select id, user_id, conversation_id, prompt, files_note, state, answer, cause,
                   input_tokens, output_tokens, cost_usd, started_at, finished_at
            from assistant_turn
            """;

    private final JdbcClient database;

    public AssistantRepository(JdbcClient database) {
        this.database = database;
    }

    /** Заводит Разговор владельца, пока без сеанса. */
    public AssistantConversationId createConversation(UserId owner, Instant createdAt) {
        Long id = database.sql("""
                        insert into assistant_conversation (user_id, created_at)
                        values (?, ?)
                        returning id
                        """)
                .params(owner.value(), Timestamp.from(createdAt))
                .query(Long.class)
                .single();
        return new AssistantConversationId(id);
    }

    /** Разговор владельца; чужой и несуществующий — пусто. */
    public Optional<AssistantConversation> findConversation(UserId owner, AssistantConversationId id) {
        return database.sql("""
                        select id, user_id, session_id, created_at
                        from assistant_conversation
                        where user_id = ? and id = ?
                        """)
                .params(owner.value(), id.value())
                .query((rs, rowNum) -> new AssistantConversation(
                        new AssistantConversationId(rs.getLong("id")),
                        new UserId(rs.getLong("user_id")),
                        rs.getString("session_id"),
                        rs.getTimestamp("created_at").toInstant()))
                .optional();
    }

    /**
     * Разговор владельца, взятый на запись до конца транзакции, — перед
     * удалением: Реплика, заводимая в него одновременно, ждёт ключа
     * и после удаления получает отказ базы (design.md conversation-owns-drafts,
     * Р4). Чужой и несуществующий — пусто.
     */
    public Optional<AssistantConversation> lockConversation(UserId owner, AssistantConversationId id) {
        return database.sql("""
                        select id, user_id, session_id, created_at
                        from assistant_conversation
                        where user_id = ? and id = ?
                        for update
                        """)
                .params(owner.value(), id.value())
                .query((rs, rowNum) -> new AssistantConversation(
                        new AssistantConversationId(rs.getLong("id")),
                        new UserId(rs.getLong("user_id")),
                        rs.getString("session_id"),
                        rs.getTimestamp("created_at").toInstant()))
                .optional();
    }

    /** Идёт ли Реплика в Разговоре владельца. */
    public boolean hasRunningTurn(UserId owner, AssistantConversationId conversation) {
        return database.sql("""
                        select exists (select 1 from assistant_turn
                                       where user_id = ? and conversation_id = ? and state = 'RUNNING')
                        """)
                .params(owner.value(), conversation.value())
                .query(Boolean.class)
                .single();
    }

    /**
     * Удаляет Разговор владельца; Реплики и ход уходят каскадом. Данные
     * областей ({@link ConversationContent}) вызывающий убирает раньше:
     * их ключи на Разговор без каскада. Чужой не трогает.
     *
     * @return удалён ли Разговор
     */
    public boolean deleteConversation(UserId owner, AssistantConversationId id) {
        return database.sql("delete from assistant_conversation where user_id = ? and id = ?")
                .params(owner.value(), id.value())
                .update() == 1;
    }

    /**
     * Записывает сеанс Claude Code в Разговор владельца — тот, что процесс
     * назвал первым событием Реплики. Чужой Разговор не трогает.
     */
    public void recordSession(UserId owner, AssistantConversationId id, String session) {
        database.sql("update assistant_conversation set session_id = ? where user_id = ? and id = ?")
                .params(session, owner.value(), id.value())
                .update();
    }

    /**
     * Даёт название Разговору владельца, если названия у него ещё нет
     * (design.md assistant-three-panes, Р3).
     *
     * @return {@code true} — название записано; {@code false} — Разговор уже
     *         назван, чужой или его нет
     */
    public boolean nameConversation(UserId owner, AssistantConversationId id, String title) {
        return database.sql("""
                        update assistant_conversation set title = ?
                        where user_id = ? and id = ? and title is null
                        """)
                .params(title, owner.value(), id.value())
                .update() == 1;
    }

    /** Название Разговора владельца; пусто — не назван, чужой или его нет. */
    public Optional<String> conversationTitle(UserId owner, AssistantConversationId id) {
        return database.sql("select title from assistant_conversation where user_id = ? and id = ?")
                .params(owner.value(), id.value())
                .query(String.class)
                .optional();
    }

/**
     * Заводит Реплику владельца без файлов.
     *
     * @see #startTurn(UserId, AssistantConversationId, String, String, Instant)
     */
    public AssistantTurnId startTurn(UserId owner, AssistantConversationId conversation, String prompt,
            Instant startedAt) {
        return startTurn(owner, conversation, prompt, null, startedAt);
    }

    /**
     * Заводит Реплику владельца в его Разговоре в состоянии «работаю».
     *
     * @param prompt    слова учителя; у запроса из одних файлов — пустая строка
     * @param filesNote строки о файлах запроса; {@code null} — без файлов
     *                  (design.md assistant-layout-tidy, Р1)
     * @throws AssistantBusyException у владельца уже идёт Реплика — отказ
     *                                частичного уникального индекса
     * @throws org.springframework.dao.DataIntegrityViolationException Разговор
     *                                чужой: составной ключ строку не примет
     */
    public AssistantTurnId startTurn(UserId owner, AssistantConversationId conversation, String prompt,
            String filesNote, Instant startedAt) {
        try {
            Long id = database.sql("""
                            insert into assistant_turn (user_id, conversation_id, prompt, files_note, state, started_at)
                            values (?, ?, ?, ?, 'RUNNING', ?)
                            returning id
                            """)
                    .params(owner.value(), conversation.value(), prompt, filesNote, Timestamp.from(startedAt))
                    .query(Long.class)
                    .single();
            return new AssistantTurnId(id);
        } catch (DuplicateKeyException busy) {
            throw new AssistantBusyException();
        }
    }

    /** Реплика владельца; чужая и несуществующая — пусто. */
    public Optional<AssistantTurn> findTurn(UserId owner, AssistantTurnId id) {
        return database.sql(TURN_COLUMNS + "where user_id = ? and id = ?")
                .params(owner.value(), id.value())
                .query(AssistantRepository::turn)
                .optional();
    }

    /** Реплики Разговора владельца в порядке начала; у чужого — пусто. */
    public List<AssistantTurn> turnsOf(UserId owner, AssistantConversationId conversation) {
        return database.sql(TURN_COLUMNS + "where user_id = ? and conversation_id = ? order by id")
                .params(owner.value(), conversation.value())
                .query(AssistantRepository::turn)
                .list();
    }

    /**
     * Идущая Реплика владельца — их не больше одной (частичный уникальный
     * индекс); чужая не видна.
     */
    public Optional<AssistantTurn> findRunningTurn(UserId owner) {
        return database.sql(TURN_COLUMNS + "where user_id = ? and state = 'RUNNING'")
                .param(owner.value())
                .query(AssistantRepository::turn)
                .optional();
    }

    /**
     * Разговоры владельца, в которых есть Реплики, — новые по последней
     * Реплике сверху. Разговор без Реплик (первая отклонена) не попадает:
     * показывать в нём нечего.
     */
    public List<ConversationSummary> conversationsOf(UserId owner, int limit) {
        return database.sql("""
                        select c.id, c.title, max(t.started_at) as last_turn_at,
                               (select coalesce(nullif(f.prompt, ''), f.files_note) from assistant_turn f
                                where f.user_id = c.user_id and f.conversation_id = c.id
                                order by f.id limit 1) as first_prompt
                        from assistant_conversation c
                        join assistant_turn t on t.conversation_id = c.id and t.user_id = c.user_id
                        where c.user_id = ?
                        group by c.id, c.user_id, c.title
                        order by last_turn_at desc, c.id desc
                        limit ?
                        """)
                .params(owner.value(), limit)
                .query((rs, rowNum) -> new ConversationSummary(
                        new AssistantConversationId(rs.getLong("id")),
                        rs.getTimestamp("last_turn_at").toInstant(),
                        rs.getString("first_prompt"),
                        rs.getString("title")))
                .list();
    }

    /**
     * Сводки названных Разговоров владельца, у которых есть Реплики, — для
     * списка вычитки (design.md conversation-owns-drafts, Р9). Чужих и пустых
     * в ответе нет; порядок не задан.
     */
    public List<ConversationSummary> summariesOf(UserId owner, Collection<AssistantConversationId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return database.sql("""
                        select c.id, c.title, max(t.started_at) as last_turn_at,
                               (select coalesce(nullif(f.prompt, ''), f.files_note) from assistant_turn f
                                where f.user_id = c.user_id and f.conversation_id = c.id
                                order by f.id limit 1) as first_prompt
                        from assistant_conversation c
                        join assistant_turn t on t.conversation_id = c.id and t.user_id = c.user_id
                        where c.user_id = :owner and c.id in (:ids)
                        group by c.id, c.user_id, c.title
                        """)
                .param("owner", owner.value())
                .param("ids", ids.stream().map(AssistantConversationId::value).toList())
                .query((rs, rowNum) -> new ConversationSummary(
                        new AssistantConversationId(rs.getLong("id")),
                        rs.getTimestamp("last_turn_at").toInstant(),
                        rs.getString("first_prompt"),
                        rs.getString("title")))
                .list();
    }

    /** Последний Разговор владельца с Репликами — тот, где говорили позже всего. */
    public Optional<ConversationSummary> latestConversation(UserId owner) {
        return conversationsOf(owner, 1).stream().findFirst();
    }

    /**
     * Дописывает строку хода в Реплику владельца следующим номером. Строки
     * пишет один поток Реплики, по очереди, поэтому номер считается выборкой,
     * а не последовательностью. Чужую Реплику база не примет.
     */
    public void addStep(UserId owner, AssistantTurnId turn, String toolName, String arguments) {
        database.sql("""
                        insert into assistant_turn_step (turn_id, user_id, position, tool_name, arguments)
                        select ?, ?, coalesce(max(position), 0) + 1, ?, ?
                        from assistant_turn_step
                        where turn_id = ? and user_id = ?
                        """)
                .params(turn.value(), owner.value(), toolName, arguments, turn.value(), owner.value())
                .update();
    }

    /** Строки хода Реплики владельца в порядке вызова; у чужой — пусто. */
    public List<TurnStep> stepsOf(UserId owner, AssistantTurnId turn) {
        return database.sql("""
                        select position, tool_name, arguments
                        from assistant_turn_step
                        where user_id = ? and turn_id = ?
                        order by position
                        """)
                .params(owner.value(), turn.value())
                .query((rs, rowNum) -> new TurnStep(rs.getInt("position"), rs.getString("tool_name"),
                        rs.getString("arguments")))
                .list();
    }

    /**
     * Записывает исход идущей Реплики владельца. Реплику, уже пришедшую
     * в конечное состояние, и чужую не трогает: исход пишется один раз.
     *
     * @return записан ли исход
     */
    public boolean finishTurn(UserId owner, AssistantTurnId turn, TurnOutcome outcome) {
        int updated = database.sql("""
                        update assistant_turn
                        set state = ?, answer = ?, cause = ?, input_tokens = ?, output_tokens = ?,
                            cost_usd = ?, finished_at = ?
                        where user_id = ? and id = ? and state = 'RUNNING'
                        """)
                .params(outcome.state().name(), outcome.answer(), outcome.cause(), outcome.inputTokens(),
                        outcome.outputTokens(), outcome.costUsd(), Timestamp.from(outcome.finishedAt()),
                        owner.value(), turn.value())
                .update();
        return updated == 1;
    }

    /**
     * Уборка при старте, без владельца (класс ADR-0036): каждая Реплика
     * в «работаю» становится «прервано перезапуском» с причиной. Наружу
     * ничего не отдаёт, кроме числа помеченных.
     */
    public int interruptRunning(String cause, Instant at) {
        return database.sql("""
                        update assistant_turn
                        set state = 'INTERRUPTED', cause = ?, finished_at = ?
                        where state = 'RUNNING'
                        """)
                .params(cause, Timestamp.from(at))
                .update();
    }

    /**
     * Уборка по сроку, без владельца (класс ADR-0036; design.md
     * conversation-owns-drafts, Р6): Разговоры <b>всех</b> учителей, в которых
     * последняя Реплика — а без Реплик заведение — раньше момента и нет идущей
     * Реплики. Отдаёт только то, что нужно для удаления тем же путём, что
     * вручную; наружу эти Разговоры не показывает никто.
     */
    public List<AssistantConversation> staleConversations(Instant before) {
        return database.sql("""
                        select c.id, c.user_id, c.session_id, c.created_at
                        from assistant_conversation c
                        where coalesce((select max(t.started_at) from assistant_turn t
                                        where t.user_id = c.user_id and t.conversation_id = c.id),
                                       c.created_at) < ?
                          and not exists (select 1 from assistant_turn r
                                          where r.user_id = c.user_id and r.conversation_id = c.id
                                            and r.state = 'RUNNING')
                        order by c.id
                        """)
                .param(Timestamp.from(before))
                .query((rs, rowNum) -> new AssistantConversation(
                        new AssistantConversationId(rs.getLong("id")),
                        new UserId(rs.getLong("user_id")),
                        rs.getString("session_id"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    private static AssistantTurn turn(ResultSet rs, int rowNum) throws SQLException {
        Timestamp finished = rs.getTimestamp("finished_at");
        return new AssistantTurn(
                new AssistantTurnId(rs.getLong("id")),
                new UserId(rs.getLong("user_id")),
                new AssistantConversationId(rs.getLong("conversation_id")),
                rs.getString("prompt"),
                rs.getString("files_note"),
                TurnState.valueOf(rs.getString("state")),
                rs.getString("answer"),
                rs.getString("cause"),
                rs.getObject("input_tokens", Long.class),
                rs.getObject("output_tokens", Long.class),
                rs.getObject("cost_usd", BigDecimal.class),
                rs.getTimestamp("started_at").toInstant(),
                finished == null ? null : finished.toInstant());
    }
}
