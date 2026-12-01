package ru.locus.user;

import java.time.Instant;

/**
 * Запись устройства — серия долгого входа (ADR-0067).
 *
 * Устройство, на котором пользователь вошёл формой, получает куку
 * «серия:токен». Серия постоянна, токен меняется при каждом автовходе;
 * прежний помнится, чтобы в короткое окно после смены принять его ещё раз
 * от параллельного запроса той же вкладки.
 *
 * @param series        постоянный идентификатор устройства
 * @param login         имя входа учётной записи — так её знает Spring Security
 * @param token         текущий токен
 * @param previousToken токен до последней смены; {@code null}, если смены не было
 * @param lastUsed      время последней смены токена: от него считаются и срок, и окно
 */
public record DeviceLogin(String series, String login, String token, String previousToken, Instant lastUsed) {
}
