package ru.locus.problem;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.user.UserId;

/**
 * Хранение черновиков сборки (ADR-0044).
 *
 * Черновик принадлежит загрузившему, и потому, как у репозиториев личного
 * контура, у каждого метода работы с черновиками есть параметр владельца
 * {@link UserId}, а в каждом SQL — {@code user_id = ?} (ADR-0027): чужой
 * черновик неотличим от несуществующего — чтение его не отдаёт, удаление
 * не трогает.
 *
 * Черновик бывает <b>черновиком формы</b> Задачи ({@code conversation_id}
 * пуст) и <b>файлом Разговора</b> (ADR-0070). Чтения принимают
 * {@link ConversationScope}: Помощник видит только файлы своего Разговора,
 * страница — все свои черновики. Удаления по номерам и по сроку трогают
 * только черновики формы: файл Разговора уходит вместе с Разговором.
 *
 * Исключения из правила владельца — три уборки, {@link #deleteCreatedBefore},
 * {@link #deleteFormDrafts} и {@link #fileNames}: брошенный черновик формы
 * убирается, кто бы ни открыл инструмент, при старте убираются все черновики
 * формы и файлы рабочей папки без строки. Все три наружу отдают одни имена
 * файлов — ни одного черновика они не показывают. Перечислены поимённо
 * в {@code OwnerIsRequiredByDraftsTest}.
 *
 * Черновик формы, на который ссылается строка сборки живого Черновика
 * Задачи, <b>держится</b> (ADR-0059): условие — в SQL обоих удалений.
 *
 * Файлов репозиторий не знает: кладёт и сносит их {@link AssemblyDraftService}.
 */
@Repository
public class AssemblyDraftRepository {

    /** Черновик не держится ни одной строкой сборки Черновика Задачи (ADR-0059). */
    private static final String NOT_HELD =
            " and not exists (select 1 from problem_draft_line l where l.assembly_draft_id = assembly_draft.id)";

    /** Только черновики формы Задачи — файлы Разговора живут с ним (ADR-0070). */
    private static final String FORM_ONLY = " and conversation_id is null";

    private static final String COLUMNS =
            "id, user_id, conversation_id, conversation_number, original_name, kind, content_type, page_count, file_name, created_at";

    private final JdbcClient database;

    public AssemblyDraftRepository(JdbcClient database) {
        this.database = database;
    }

    /**
     * Заводит черновик у владельца и возвращает его идентификатор.
     * {@code conversation} — Разговор файла либо {@code null} у черновика
     * формы; чужой Разговор база не примет — ключ на Разговор составной
     * с владельцем.
     *
     * <p>Файл Разговора получает номер {@code max + 1} по Разговору
     * (design.md conversation-files, Р1): файлы одного запроса, заведённые
     * в одной транзакции подряд, — номера подряд. Номер не переиспользуется,
     * потому что файл Разговора по отдельности не удаляется (ADR-0070).
     * Гонку двух отправок ловит уникальность номера в Разговоре.
     */
    public AssemblyDraftId create(UserId owner,
                                  AssistantConversationId conversation,
                                  String originalName,
                                  AssemblyDraft.Kind kind,
                                  String contentType,
                                  int pageCount,
                                  String fileName,
                                  Instant createdAt) {
        if (conversation == null) {
            Long id = database.sql("""
                            insert into assembly_draft
                                (user_id, original_name, kind, content_type, page_count, file_name, created_at)
                            values (?, ?, ?, ?, ?, ?, ?)
                            returning id
                            """)
                    .params(owner.value(), originalName, kind.name(), contentType, pageCount, fileName,
                            Timestamp.from(createdAt))
                    .query(Long.class)
                    .single();
            return new AssemblyDraftId(id);
        }
        Long id = database.sql("""
                        insert into assembly_draft
                            (user_id, conversation_id, conversation_number, original_name, kind, content_type,
                             page_count, file_name, created_at)
                        values (?, ?,
                                (select coalesce(max(conversation_number), 0) + 1 from assembly_draft
                                 where user_id = ? and conversation_id = ?),
                                ?, ?, ?, ?, ?, ?)
                        returning id
                        """)
                .params(owner.value(), conversation.value(), owner.value(), conversation.value(), originalName,
                        kind.name(), contentType, pageCount, fileName, Timestamp.from(createdAt))
                .query(Long.class)
                .single();
        return new AssemblyDraftId(id);
    }

    /**
     * Черновики владельца в области из названных — в порядке идентификаторов;
     * чужие, другого Разговора и несуществующие просто не возвращаются,
     * и отличить одни от других по ответу нельзя.
     */
    public List<AssemblyDraft> findByIds(UserId owner, ConversationScope scope, Collection<AssemblyDraftId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Object> params = new ArrayList<>();
        params.add(owner.value());
        scope.bind(params);
        ids.forEach(id -> params.add(id.value()));
        return database.sql("select " + COLUMNS + " from assembly_draft where user_id = ?"
                        + scope.condition("conversation_id") + " and id in (" + placeholders(ids.size())
                        + ") order by id")
                .params(params)
                .query(AssemblyDraftRepository::row)
                .list();
    }

    /**
     * Черновики владельца в области в порядке загрузки — список Черновиков
     * сборки для Помощника (locus-mcp, design.md, Р8). Чужих в нём нет:
     * владелец — в SQL, как у всякого чтения личного (ADR-0027).
     */
    public List<AssemblyDraft> findByOwner(UserId owner, ConversationScope scope) {
        List<Object> params = new ArrayList<>();
        params.add(owner.value());
        scope.bind(params);
        return database.sql("select " + COLUMNS + " from assembly_draft where user_id = ?"
                        + scope.condition("conversation_id") + " order by created_at, id")
                .params(params)
                .query(AssemblyDraftRepository::row)
                .list();
    }

    /**
     * Удаляет черновики формы владельца из названных и возвращает имена
     * их файлов; чужие, файлы Разговора и держимые Черновиком Задачи
     * не трогаются.
     */
    public List<String> deleteByIds(UserId owner, Collection<AssemblyDraftId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<Object> params = new ArrayList<>();
        params.add(owner.value());
        ids.forEach(id -> params.add(id.value()));
        return database.sql("delete from assembly_draft where user_id = ? and id in ("
                        + placeholders(ids.size()) + ")" + FORM_ONLY + NOT_HELD + " returning file_name")
                .params(params)
                .query(String.class)
                .list();
    }

    /**
     * Уборка по сроку — черновики формы <b>всех</b> владельцев, загруженные
     * раньше момента, кроме держимых Черновиком Задачи. Возвращает только
     * имена файлов.
     */
    public List<String> deleteCreatedBefore(Instant moment) {
        return database.sql("delete from assembly_draft where created_at < ?" + FORM_ONLY + NOT_HELD
                        + " returning file_name")
                .param(Timestamp.from(moment))
                .query(String.class)
                .list();
    }

    /**
     * Уборка при старте — все черновики формы: незавершённая форма
     * перезапуска не переживает. Файлы Разговоров остаются. Возвращает
     * только имена файлов.
     */
    public List<String> deleteFormDrafts() {
        return database.sql("delete from assembly_draft where true" + FORM_ONLY + NOT_HELD + " returning file_name")
                .query(String.class)
                .list();
    }

    /**
     * Имена файлов всех черновиков — чтобы при старте снести файлы рабочей
     * папки, которым строки не досталось (оборванная загрузка, прежние
     * версии). Ни одного черновика наружу не отдаёт.
     */
    public List<String> fileNames() {
        return database.sql("select file_name from assembly_draft")
                .query(String.class)
                .list();
    }

    /** Число файлов Разговора владельца; у чужого — ноль. */
    public int countInConversation(UserId owner, AssistantConversationId conversation) {
        return database.sql("select count(*) from assembly_draft where user_id = ? and conversation_id = ?")
                .params(owner.value(), conversation.value())
                .query(Integer.class)
                .single();
    }

    /**
     * Число файлов в каждом из Разговоров владельца — одним запросом
     * группировкой; Разговора без файлов и чужого в ответе нет.
     */
    public Map<AssistantConversationId, Integer> countByConversation(UserId owner,
            Collection<AssistantConversationId> conversations) {
        if (conversations.isEmpty()) {
            return Map.of();
        }
        List<Object> params = new ArrayList<>();
        params.add(owner.value());
        conversations.forEach(id -> params.add(id.value()));
        return database.sql("select conversation_id, count(*) as files from assembly_draft where user_id = ?"
                        + " and conversation_id in (" + placeholders(conversations.size()) + ") group by conversation_id")
                .params(params)
                .query((rs, rowNum) -> Map.entry(new AssistantConversationId(rs.getLong("conversation_id")),
                        rs.getInt("files")))
                .list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Удаляет все файлы Разговора владельца — с Разговором (ADR-0070) —
     * и возвращает имена их файлов. Черновики Задачи Разговора, ссылающиеся
     * на них, вызывающий удаляет раньше. Чужой Разговор не трогает.
     */
    public List<String> deleteInConversation(UserId owner, AssistantConversationId conversation) {
        return database.sql("delete from assembly_draft where user_id = ? and conversation_id = ? returning file_name")
                .params(owner.value(), conversation.value())
                .query(String.class)
                .list();
    }

    private static String placeholders(int count) {
        return String.join(", ", Collections.nCopies(count, "?"));
    }

    private static AssemblyDraft row(ResultSet rs, int rowNum) throws SQLException {
        Long conversation = rs.getObject("conversation_id", Long.class);
        return new AssemblyDraft(
                new AssemblyDraftId(rs.getLong("id")),
                new UserId(rs.getLong("user_id")),
                Optional.ofNullable(conversation).map(AssistantConversationId::new),
                Optional.ofNullable(rs.getObject("conversation_number", Integer.class)),
                rs.getString("original_name"),
                AssemblyDraft.Kind.valueOf(rs.getString("kind")),
                rs.getString("content_type"),
                rs.getInt("page_count"),
                rs.getString("file_name"),
                rs.getTimestamp("created_at").toInstant());
    }
}
