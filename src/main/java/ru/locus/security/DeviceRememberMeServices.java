package ru.locus.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.AbstractRememberMeServices;
import org.springframework.security.web.authentication.rememberme.InvalidCookieException;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationException;
import ru.locus.user.DeviceLogin;
import ru.locus.user.DeviceLoginRepository;

/**
 * Долгий вход устройства (ADR-0067): вход формой запоминает устройство
 * на неделю простоя, и пока запись жива, устройство входит само — после
 * истечения сеанса и после перезапуска.
 *
 * Готовый {@code PersistentTokenBasedRememberMeServices} не взят
 * (design.md изменения {@code device-remember-login}, Р1): его выход
 * удаляет записи всех устройств пользователя, а сверка токена не знает
 * окна, в которое прежний токен ещё принимается, — две вкладки после
 * истечения сеанса выбрасывали бы учителя отовсюду. Куку, её разбор,
 * снятие при отказе и проверку учётной записи даёт базовый класс.
 *
 * Кука — {@value #COOKIE}: префикс {@code __Host-} требует {@code Secure},
 * путь {@code /} и отсутствие домена; {@code HttpOnly} ставит базовый класс,
 * {@code SameSite=Lax} — здесь.
 */
public class DeviceRememberMeServices extends AbstractRememberMeServices {

    public static final String COOKIE = "__Host-remember-me";

    /** Срок записи устройства — неделя без единого автовхода. */
    public static final Duration LIFETIME = Duration.ofDays(7);

    /**
     * Сколько после смены токена принимается прежний: параллельные запросы
     * Unpoly и вторая вкладка приходят со старой кукой в пределах секунд.
     */
    static final Duration GRACE = Duration.ofSeconds(30);

    private static final int TOKEN_BYTES = 16;

    private final DeviceLoginRepository devices;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public DeviceRememberMeServices(String key, UserDetailsService accounts,
                                    DeviceLoginRepository devices, Clock clock) {
        super(key, accounts);
        this.devices = devices;
        this.clock = clock;
        setCookieName(COOKIE);
        setUseSecureCookie(true);
        setAlwaysRemember(true);
        setTokenValiditySeconds((int) LIFETIME.toSeconds());
        setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
    }

    /** Вход формой: новая запись устройства и попутная уборка просроченных. */
    @Override
    protected void onLoginSuccess(HttpServletRequest request, HttpServletResponse response,
                                  Authentication authentication) {
        Instant now = clock.instant();
        devices.deleteUsedBefore(now.minus(LIFETIME));
        String series = generate();
        String token = generate();
        devices.create(authentication.getName(), series, token, now);
        setCookie(new String[] {series, token}, getTokenValiditySeconds(), request, response);
    }

    @Override
    protected UserDetails processAutoLoginCookie(String[] cookieTokens, HttpServletRequest request,
                                                 HttpServletResponse response) {
        if (cookieTokens.length != 2) {
            throw new InvalidCookieException("Кука долгого входа должна нести серию и токен");
        }
        String series = cookieTokens[0];
        String presented = cookieTokens[1];
        DeviceLogin device = devices.find(series).orElseThrow(() ->
                new RememberMeAuthenticationException("Записи устройства нет"));
        Instant now = clock.instant();
        if (device.lastUsed().plus(LIFETIME).isBefore(now)) {
            devices.delete(series);
            throw new RememberMeAuthenticationException("Запись устройства просрочена");
        }

        if (presented.equals(device.token())) {
            String fresh = generate();
            if (devices.replaceToken(series, presented, fresh, now)) {
                setCookie(new String[] {series, fresh}, getTokenValiditySeconds(), request, response);
                return getUserDetailsService().loadUserByUsername(device.login());
            }
            // Параллельный запрос успел сменить токен раньше: предъявленный
            // стал прежним, и судьбу решает окно — по свежей строке.
            device = devices.find(series).orElseThrow(() ->
                    new RememberMeAuthenticationException("Записи устройства нет"));
        }

        if (presented.equals(device.previousToken())
                && !device.lastUsed().plus(GRACE).isBefore(now)) {
            // Токен не меняется: в ответ — текущий, и все вкладки сходятся к нему.
            setCookie(new String[] {series, device.token()}, getTokenValiditySeconds(), request, response);
            return getUserDetailsService().loadUserByUsername(device.login());
        }

        // Кража: записи всех устройств пользователя удаляются. Отказ — обычный,
        // не CookieTheftException: тот базовый класс пробрасывает наружу,
        // и посетитель увидел бы страницу ошибки вместо формы входа.
        devices.deleteAllOf(device.login());
        throw new RememberMeAuthenticationException("Предъявлен чужой токен записи устройства: "
                + "все долгие входы пользователя завершены");
    }

    /** Выход завершает долгий вход только этого устройства (ADR-0067). */
    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        seriesOf(request).ifPresent(devices::delete);
        super.logout(request, response, authentication);
    }

    /**
     * Завести запись текущему устройству заново — после смены пароля,
     * удалившей записи всех устройств пользователя.
     */
    public void rememberAgain(HttpServletRequest request, HttpServletResponse response,
                              Authentication authentication) {
        onLoginSuccess(request, response, authentication);
    }

    private Optional<String> seriesOf(HttpServletRequest request) {
        String cookie = extractRememberMeCookie(request);
        if (cookie == null || cookie.isEmpty()) {
            return Optional.empty();
        }
        try {
            String[] tokens = decodeCookie(cookie);
            return tokens.length == 2 ? Optional.of(tokens[0]) : Optional.empty();
        } catch (InvalidCookieException unreadable) {
            return Optional.empty();
        }
    }

    private String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
