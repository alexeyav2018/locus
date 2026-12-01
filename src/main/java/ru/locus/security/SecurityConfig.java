package ru.locus.security;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import ru.locus.Addresses;
import ru.locus.user.CurrentUser;
import ru.locus.user.DeviceLoginRepository;

/**
 * Настройка входа: форма, серверная сессия, долгий вход устройства,
 * закрытые адреса (ADR-0026, ADR-0067).
 *
 * Здесь стоит только грубый рубеж — «всё требует входа». Разграничение по
 * ролям на уровне адресов сознательно не дублируется: оно живёт на методах
 * сервисов (standards.md, «Слои и границы»), а два описания одного правила
 * расходятся молча.
 *
 * CSRF-защита включена: формы Thymeleaf подставляют токен сами, и отключать
 * её на серверных формах незачем. Токен хранится в куке, а не в сессии
 * (ADR-0067): форма, открытая до истечения сессии или до перезапуска,
 * отправляется с тем же токеном, и введённое не пропадает.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    /**
     * Делегирующий кодировщик: хеш хранится в виде {@code {алгоритм}хеш},
     * поэтому алгоритм можно сменить позже, не трогая уже сохранённые пароли —
     * старые проверяются прежним, новые пишутся новым.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * Реестр живых сеансов — чтобы «завершить все входы» обрывал и сеанс,
     * которым уже пользуются, а не только записи устройств (Р8).
     */
    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** Без него реестр не узнаёт об истёкших и закрытых сеансах. */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    /**
     * Ключ подписывает токен проверки подлинности долгого входа в памяти
     * процесса; в куку он не попадает. Случайный на каждый запуск: записи
     * устройств лежат в базе и переживают перезапуск и без него.
     */
    @Bean
    public DeviceRememberMeServices deviceRememberMeServices(AccountDetailsService accounts,
                                                             DeviceLoginRepository devices, Clock clock) {
        return new DeviceRememberMeServices(UUID.randomUUID().toString(), accounts, devices, clock);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, CurrentUser currentUser,
                                                   DeviceRememberMeServices rememberMe,
                                                   SessionRegistry sessions) throws Exception {
        CookieCsrfTokenRepository csrfTokens = new CookieCsrfTokenRepository();
        // Secure — по соединению (умолчание): браузерные тесты ходят по HTTP
        // не на localhost, и кука с Secure там потерялась бы вместе со входом.
        csrfTokens.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        // Обычные места статики Spring Boot и /vendor/** — оттуда каркас берёт
        // Unpoly (ADR-0066, UnpolyResources). Этот адрес в обычные места
        // не входит, а форме входа и смене пароля скрипт нужен так же.
        // Манифест и его значки — тоже: браузер читает их со страницы входа.
        RequestMatcher staticResources = new OrRequestMatcher(
                PathRequest.toStaticResources().atCommonLocations(),
                PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/vendor/**"),
                PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/manifest.webmanifest"),
                PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/icon.svg"),
                PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/icon-192.png"),
                PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/icon-512.png"));
        http
                // Рамок нет ни у нас, ни у чужих: PDF на странице просмотра
                // показан картинками страниц (ADR-0052), встраивать нечего.
                .headers(headers -> headers.frameOptions(frame -> frame.deny()))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(staticResources).permitAll()
                        .requestMatchers(Addresses.LOGIN).permitAll()
                        // Отдача файла: пропуском служит подпись ссылки, а не сеанс.
                        // Так же устроено объектное хранилище, куда запрос идёт мимо
                        // приложения; требуй здесь входа — и два варианта хранилища
                        // повели бы себя по-разному.
                        .requestMatchers(Addresses.FILE + "/**").permitAll()
                        .anyRequest().authenticated())
                .formLogin(login -> login
                        .loginPage(Addresses.LOGIN)
                        .loginProcessingUrl(Addresses.LOGIN)
                        .defaultSuccessUrl(Addresses.HOME, true)
                        .failureUrl(Addresses.LOGIN + "?error")
                        .permitAll())
                .rememberMe(remember -> remember
                        .key(rememberMe.getKey())
                        .rememberMeServices(rememberMe)
                        // Автовход не меняет токен CSRF, как его меняет вход
                        // формой: иначе вторая вкладка с открытой формой после
                        // истечения сессии получала бы отказ (design.md, Р6).
                        .withObjectPostProcessor(new ObjectPostProcessor<RememberMeAuthenticationFilter>() {
                            @Override
                            public <O extends RememberMeAuthenticationFilter> O postProcess(O filter) {
                                filter.setSessionAuthenticationStrategy(new CompositeSessionAuthenticationStrategy(List.of(
                                        new ChangeSessionIdAuthenticationStrategy(),
                                        new RegisterSessionAuthenticationStrategy(sessions))));
                                return filter;
                            }
                        }))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens))
                // Без предела числа сеансов: реестр нужен только для того,
                // чтобы завершать их (design.md, Р8).
                .sessionManagement(session -> session
                        .maximumSessions(-1)
                        .sessionRegistry(sessions)
                        .expiredUrl(Addresses.LOGIN))
                .logout(logout -> logout
                        .logoutUrl(Addresses.LOGOUT)
                        .logoutSuccessUrl(Addresses.LOGIN + "?logout"))
                // Раньше проверки прав: иначе ограничение обходится прямым адресом.
                .addFilterBefore(new PasswordChangeFilter(currentUser, staticResources), AuthorizationFilter.class);
        return http.build();
    }
}
