package ru.locus.security;

import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import ru.locus.Addresses;
import ru.locus.user.CurrentUser;

/**
 * Настройка входа: форма, серверная сессия, закрытые адреса (ADR-0026).
 *
 * Здесь стоит только грубый рубеж — «всё требует входа». Разграничение по
 * ролям на уровне адресов сознательно не дублируется: оно живёт на методах
 * сервисов (standards.md, «Слои и границы»), а два описания одного правила
 * расходятся молча.
 *
 * CSRF-защита включена (умолчание Spring Security): формы Thymeleaf
 * подставляют токен сами, и отключать её на серверных формах незачем.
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

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, CurrentUser currentUser) throws Exception {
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
                .logout(logout -> logout
                        .logoutUrl(Addresses.LOGOUT)
                        .logoutSuccessUrl(Addresses.LOGIN + "?logout"))
                // Раньше проверки прав: иначе ограничение обходится прямым адресом.
                .addFilterBefore(new PasswordChangeFilter(currentUser, staticResources), AuthorizationFilter.class);
        return http.build();
    }
}
