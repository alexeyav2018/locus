package ru.locus.user;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Хранение записей устройств — серий долгого входа (ADR-0067).
 *
 * Записи принадлежат учётной записи, а учётные записи — общее под
 * Администратором (ADR-0027): фильтра по владельцу-учителю здесь нет,
 * {@code user_id} говорит, чей это вход, а не чей это личный контур.
 *
 * Spring Security знает пользователя по имени входа, поэтому запись
 * заводится и находится по нему; в базе хранится ключ учётной записи.
 */
@Repository
public class DeviceLoginRepository {

    private final JdbcClient database;

    public DeviceLoginRepository(JdbcClient database) {
        this.database = database;
    }

    /** Завести запись устройства для учётной записи с этим именем входа. */
    public void create(String login, String series, String token, Instant now) {
        database.sql("""
                        insert into device_login (series, user_id, token, previous_token, last_used)
                        select ?, id, ?, null, ? from user_ where login = ?
                        """)
                .params(series, token, Timestamp.from(now), login)
                .update();
    }

    public Optional<DeviceLogin> find(String series) {
        return database.sql("""
                        select d.series, u.login, d.token, d.previous_token, d.last_used
                        from device_login d
                        join user_ u on u.id = d.user_id
                        where d.series = ?
                        """)
                .param(series)
                .query(DeviceLoginRepository::row)
                .optional();
    }

    /**
     * Сменить токен, только если он всё ещё тот, что был предъявлен.
     *
     * Условие в самой записи, а не проверка перед ней: два запроса,
     * прочитавшие строку одновременно, иначе оба сменили бы токен, и кука
     * первого ответа к следующему автовходу была бы ни текущей, ни прежней —
     * то есть «украденной».
     *
     * @return {@code true}, если токен сменён этим вызовом
     */
    public boolean replaceToken(String series, String presented, String newToken, Instant now) {
        return database.sql("""
                        update device_login
                        set token = ?, previous_token = ?, last_used = ?
                        where series = ? and token = ?
                        """)
                .params(newToken, presented, Timestamp.from(now), series, presented)
                .update() == 1;
    }

    public void delete(String series) {
        database.sql("delete from device_login where series = ?").param(series).update();
    }

    public void deleteAllOf(String login) {
        database.sql("delete from device_login where user_id = (select id from user_ where login = ?)")
                .param(login)
                .update();
    }

    public void deleteAllOf(UserId user) {
        database.sql("delete from device_login where user_id = ?").param(user.value()).update();
    }

    /**
     * Уборка просроченных записей всех пользователей — попутно, при входе
     * формой: фоновых процессов нет (ADR-0014).
     */
    public void deleteUsedBefore(Instant moment) {
        database.sql("delete from device_login where last_used < ?").param(Timestamp.from(moment)).update();
    }

    public int countOf(String login) {
        return database.sql("""
                        select count(*) from device_login
                        where user_id = (select id from user_ where login = ?)
                        """)
                .param(login)
                .query(Integer.class)
                .single();
    }

    private static DeviceLogin row(ResultSet rs, int rowNum) throws SQLException {
        return new DeviceLogin(
                rs.getString("series"),
                rs.getString("login"),
                rs.getString("token"),
                rs.getString("previous_token"),
                rs.getTimestamp("last_used").toInstant());
    }
}
