package ru.locus;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Требование «Перенаправление за обратным прокси сохраняет схему браузера».
 *
 * Запрос идёт от {@code localhost} — доверенного адреса, ровно как nginx
 * стенда, обращающийся к {@code 127.0.0.1:8080}. Проверяется заголовок
 * {@code Location} настоящего ответа, а не свойство настройки: опечатка
 * в имени свойства оставила бы его непрочитанным, и контейнер тихо строил
 * бы адрес со схемой соединения.
 */
class ForwardedSchemeTest extends IntegrationTest {

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    /** Сценарий «Запрос по HTTPS через прокси». */
    @Test
    void aRedirectBehindTheProxyKeepsTheBrowsersHttpsScheme() throws Exception {
        HttpResponse<Void> response = send(HttpRequest.newBuilder(closedPage())
                .header("X-Forwarded-Proto", "https")
                .build());

        assertThat(response.statusCode()).as("закрытая страница без входа ведёт на вход").isEqualTo(302);
        assertThat(location(response))
                .as("адрес перенаправления — со схемой, по которой браузер пришёл к прокси")
                .startsWith("https://")
                .endsWith("/login");
    }

    /** Сценарий «Запрос без заголовка прокси». */
    @Test
    void aDirectRequestIsRedirectedByTheSchemeOfTheConnection() throws Exception {
        HttpResponse<Void> response = send(HttpRequest.newBuilder(closedPage()).build());

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(location(response))
                .as("без заголовка схема — по соединению, как прежде")
                .startsWith("http://")
                .endsWith("/login");
    }

    private URI closedPage() {
        return URI.create("http://localhost:" + port + "/assignments");
    }

    private HttpResponse<Void> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.discarding());
    }

    private static String location(HttpResponse<Void> response) {
        return response.headers().firstValue("Location").orElse("");
    }
}
