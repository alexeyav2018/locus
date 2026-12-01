package ru.locus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Посетитель системы: настоящий HTTP, свои cookie на весь сеанс и токен CSRF,
 * взятый из разметки, как его взял бы браузер.
 *
 * Подмены безопасности здесь нет намеренно: половина проверяемого в этом
 * изменении живёт в цепочке фильтров, и тест, обошедший её, проверил бы
 * не то, чем пользуются люди.
 *
 * Переадресации не выполняются автоматически — за ними и наблюдают тесты
 * («обращение приводит к форме входа»).
 */
public final class Browser {

    /** Токен CSRF Thymeleaf подставляет в форму скрытым полем. */
    private static final Pattern CSRF = Pattern.compile(
            "name=\"_csrf\"\\s+value=\"([^\"]+)\"|value=\"([^\"]+)\"\\s+name=\"_csrf\"");

    /**
     * Что говорит о себе браузер: страницу он просит как HTML. Без этого
     * заголовка Spring отвечает на ошибку JSON-ом, а не страницей ошибки.
     */
    private static final String ACCEPT = "text/html,application/xhtml+xml,*/*;q=0.8";

    private final CookieManager cookies = new CookieManager();

    private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(new LocalhostIsSecure(cookies))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final String baseUrl;

    public Browser(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    public record Page(int status, String contentType, String body, String location,
                       java.util.Optional<String> frameOptions, Optional<String> etag,
                       Optional<String> cacheControl, Optional<String> disposition,
                       List<String> setCookies) {

        public boolean redirectsTo(String path) {
            return (status == 302 || status == 303) && location != null && location.endsWith(path);
        }
    }

    public Page get(String path) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).header("Accept", ACCEPT).GET().build());
    }

    /** Повторный запрос с меткой из прошлого ответа — как браузер сверяет свой кэш. */
    public Page getIfNoneMatch(String path, String etag) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Accept", ACCEPT)
                .header("If-None-Match", etag)
                .GET().build());
    }

    /** Переходит по адресу и, если ответ — переадресация, идёт по ней. */
    public Page follow(String path) {
        Page page = get(path);
        return page.location() == null ? page : get(relative(page.location()));
    }

    public Page postForm(String action, Map<String, String> fields) {
        List<Map.Entry<String, String>> ordered = new ArrayList<>();
        fields.forEach((name, value) -> ordered.add(Map.entry(name, value)));
        return postForm(action, ordered);
    }

    /**
     * Отправка формы, в которой одно имя поля повторяется, — как шлёт
     * браузер группу галочек с общим именем. {@code Map} такого не выразит,
     * поэтому поля идут списком пар в порядке отправки.
     */
    public Page postForm(String action, List<Map.Entry<String, String>> fields) {
        List<Map.Entry<String, String>> withToken = new ArrayList<>(fields);
        withToken.add(Map.entry("_csrf", csrfTokenFrom(action)));
        return send(HttpRequest.newBuilder(URI.create(baseUrl + action))
                .header("Accept", ACCEPT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(urlEncoded(withToken), StandardCharsets.UTF_8))
                .build());
    }

    /**
     * Отправка формы с файлами — тем же multipart, каким её шлёт браузер.
     *
     * Своя сборка тела, а не библиотека: части здесь две-три, а подмена
     * отправки означала бы, что разбор запроса приложением никто не проверял.
     *
     * @param files имя поля -> пара «имя файла, содержимое»; пустое содержимое
     *              означает незаполненное поле выбора файла
     */
    public Page postMultipart(String action, Map<String, String> fields, Map<String, byte[]> files) {
        List<FilePart> parts = new ArrayList<>();
        files.forEach((name, content) -> parts.add(new FilePart(name, name + ".pdf", "application/pdf", content)));
        return postMultipart(action, fields, parts);
    }

    /**
     * Часть формы с файлом: поле, имя файла, тип содержимого и байты.
     * Несколько частей с одним полем — это «выбрано несколько файлов»
     * в одном {@code <input type="file" multiple>}.
     */
    public record FilePart(String field, String filename, String contentType, byte[] content) {
    }

    /**
     * Отправка формы с файлами, у каждого — своё поле, имя и тип: так
     * уходит приём Работы с несколькими снимками в одном поле.
     */
    public Page postMultipart(String action, Map<String, String> fields, List<FilePart> files) {
        return postMultipart(action, List.copyOf(new LinkedHashMap<>(fields).entrySet()), files);
    }

    /**
     * Отправка формы с файлами, в которой поле повторяется, — как строки
     * сборки PDF Задачи: «черновик», «с», «по» идут по одному в каждой строке.
     */
    public Page postMultipart(String action, List<Map.Entry<String, String>> fields, List<FilePart> files) {
        String boundary = "----locus" + java.util.UUID.randomUUID();
        var body = new java.io.ByteArrayOutputStream();
        List<Map.Entry<String, String>> withToken = new ArrayList<>(fields);
        withToken.add(Map.entry("_csrf", csrfTokenFrom(action)));

        withToken.forEach(field -> write(body, "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + field.getKey() + "\"\r\n\r\n"
                + field.getValue() + "\r\n"));
        for (FilePart file : files) {
            write(body, "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + file.field() + "\"; filename=\"" + file.filename() + "\"\r\n"
                    + "Content-Type: " + file.contentType() + "\r\n\r\n");
            write(body, file.content());
            write(body, "\r\n");
        }
        write(body, "--" + boundary + "--\r\n");

        return send(HttpRequest.newBuilder(URI.create(baseUrl + action))
                .header("Accept", ACCEPT)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build());
    }

    /** Содержимое по ссылке — байтами, как их получил бы браузер. */
    public byte[] getBytes(String path) {
        try {
            HttpResponse<byte[]> response = http.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + path)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            return response.statusCode() == 200 ? response.body() : new byte[0];
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void write(java.io.ByteArrayOutputStream body, String text) {
        write(body, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void write(java.io.ByteArrayOutputStream body, byte[] bytes) {
        body.writeBytes(bytes);
    }

    /**
     * Отправка формы с токеном, взятым раньше, — как форма, открытая
     * на странице до истечения сеанса и отправленная после.
     */
    public Page postForm(String action, Map<String, String> fields, String csrfToken) {
        List<Map.Entry<String, String>> withToken = new ArrayList<>(fields.entrySet());
        withToken.add(Map.entry("_csrf", csrfToken));
        return send(HttpRequest.newBuilder(URI.create(baseUrl + action))
                .header("Accept", ACCEPT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(urlEncoded(withToken), StandardCharsets.UTF_8))
                .build());
    }

    /** Токен CSRF из формы на странице — как его держит открытая страница. */
    public String csrfToken(String path) {
        return token(get(path).body())
                .orElseThrow(() -> new IllegalStateException("На странице " + path + " нет токена CSRF"));
    }

    /** Кука, которую браузер сейчас хранит для системы. */
    public Optional<HttpCookie> cookie(String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals(name))
                .findFirst();
    }

    /** Положить куку как есть — второе устройство с той же кукой, подделка. */
    public void putCookie(String name, String value) {
        cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals(name))
                .toList()
                .forEach(cookie -> cookies.getCookieStore().remove(null, cookie));
        HttpCookie cookie = new HttpCookie(name, value);
        cookie.setPath("/");
        cookie.setVersion(0);
        cookies.getCookieStore().add(URI.create(secureBase()), cookie);
    }

    /**
     * Сеанс, которого сервер не знает, — так выглядит обращение после
     * истечения сеанса или после перезапуска системы: кука сеанса у браузера
     * осталась, а на сервере за ней ничего нет.
     */
    public void loseSession() {
        putCookie("JSESSIONID", "истёкший-сеанс");
    }

    private String secureBase() {
        return baseUrl.replaceFirst("^http:", "https:");
    }

    /**
     * Куки {@code Secure} на {@code http://localhost} Chrome хранит
     * и отдаёт — адрес считается защищённым. Java {@link CookieManager}
     * так не умеет, и без этой обёртки кука долгого входа не вернулась бы
     * на сервер ни разу.
     */
    private static final class LocalhostIsSecure extends CookieHandler {

        private final CookieManager delegate;

        LocalhostIsSecure(CookieManager delegate) {
            this.delegate = delegate;
        }

        @Override
        public Map<String, List<String>> get(URI uri, Map<String, List<String>> requestHeaders) throws IOException {
            return delegate.get(secure(uri), requestHeaders);
        }

        @Override
        public void put(URI uri, Map<String, List<String>> responseHeaders) throws IOException {
            delegate.put(secure(uri), responseHeaders);
        }

        private static URI secure(URI uri) {
            return "localhost".equals(uri.getHost()) && "http".equals(uri.getScheme())
                    ? URI.create("https" + uri.toString().substring("http".length()))
                    : uri;
        }
    }

    /** Вход формой — ровно так, как его выполняет человек. */
    public Page logIn(String login, String password) {
        return postForm("/login", Map.of("username", login, "password", password));
    }

    public Page logOut() {
        return postForm("/logout", Map.of());
    }

    /**
     * Берёт токен CSRF со страницы, на которой стоит форма. Токен привязан
     * к сеансу, поэтому подходит любая форма; если по адресу отправки формы
     * страницы нет, берётся форма входа.
     */
    private String csrfTokenFrom(String action) {
        return token(get(action).body())
                .or(() -> token(follow(action).body()))
                .or(() -> token(follow("/login").body()))
                .orElseThrow(() -> new IllegalStateException("На странице " + action + " нет токена CSRF"));
    }

    private static Optional<String> token(String html) {
        if (html == null) {
            return Optional.empty();
        }
        Matcher matcher = CSRF.matcher(html);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.ofNullable(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
    }

    private Page send(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Page(
                    response.statusCode(),
                    response.headers().firstValue("Content-Type").orElse(""),
                    response.body(),
                    response.headers().firstValue("Location").orElse(null),
                    response.headers().firstValue("X-Frame-Options"),
                    response.headers().firstValue("ETag"),
                    response.headers().firstValue("Cache-Control"),
                    response.headers().firstValue("Content-Disposition"),
                    response.headers().allValues("Set-Cookie"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private String relative(String location) {
        return location.startsWith(baseUrl) ? location.substring(baseUrl.length()) : location;
    }

    private static String urlEncoded(List<Map.Entry<String, String>> fields) {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> field : fields) {
            if (!body.isEmpty()) {
                body.append('&');
            }
            body.append(java.net.URLEncoder.encode(field.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(java.net.URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8));
        }
        return body.toString();
    }
}
