package ru.locus.security;

import java.util.Objects;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import ru.locus.user.LoginSessions;

/**
 * Завершение живых сеансов через реестр сеансов Spring Security
 * (design.md изменения {@code device-remember-login}, Р8).
 *
 * Сеанс не уничтожается, а помечается истёкшим: следующий его запрос
 * {@code ConcurrentSessionFilter} отправит на форму входа. Реестр живёт
 * в памяти вместе с самими сеансами — после перезапуска пусты оба.
 */
@Component
public class RegistryLoginSessions implements LoginSessions {

    private final SessionRegistry registry;

    public RegistryLoginSessions(SessionRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void endAll(String login) {
        end(login, null);
    }

    @Override
    public void endAllButCurrent(String login) {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        end(login, request == null ? null : request.getSessionId());
    }

    private void end(String login, String spared) {
        registry.getAllPrincipals().stream()
                .filter(principal -> principal instanceof UserDetails details
                        && details.getUsername().equals(login))
                .flatMap(principal -> registry.getAllSessions(principal, false).stream())
                .filter(session -> !Objects.equals(session.getSessionId(), spared))
                .forEach(SessionInformation::expireNow);
    }
}
