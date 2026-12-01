package ru.locus;

/**
 * Адреса, о которых должны договориться настройка безопасности, фильтр смены
 * пароля и контроллеры. Разъехавшиеся строки здесь — тихая дыра: адрес,
 * который фильтр считает открытым, а контроллер обслуживает под другим именем.
 */
public final class Addresses {

    public static final String HOME = "/";
    public static final String LOGIN = "/login";
    public static final String LOGOUT = "/logout";
    public static final String PASSWORD_CHANGE = "/password";
    public static final String USERS = "/users";
    public static final String TAXONOMY = "/taxonomy";
    public static final String DICTIONARIES = "/dictionaries";
    public static final String PROBLEMS = "/problems";
    public static final String THEORY = "/theory";

    /**
     * Черновики Задачи и страница вычитки (problem-intake, design.md, Р6).
     * Адрес под библиотекой, потому что из черновика заводится Задача,
     * но сами черновики личные: разграничение — по роли на сервисе
     * ({@code hasRole('ADMINISTRATOR')}) и по владельцу в репозитории.
     */
    public static final String PROBLEM_INTAKE = PROBLEMS + "/intake";

    /**
     * Личный контур Учителя. Разграничение здесь не по адресу, а по роли
     * на сервисах ({@code hasRole('TEACHER')}) и по владельцу в репозитории
     * (ADR-0027): адрес одинаков для всех Учителей, а показывают они каждому
     * своё.
     */
    public static final String STUDENTS = "/students";
    public static final String GROUPS = "/groups";
    public static final String ASSIGNMENTS = "/assignments";
    public static final String WARMUPS = "/warmups";
    public static final String WORKS = "/works";
    public static final String MASTERY = "/mastery";
    public static final String SCHEDULE = "/schedule";

    /**
     * Отдача файла по подписанной ссылке. Адрес открыт без входа: пропуск даёт
     * подпись, а не сеанс — ровно как у объектного хранилища, куда запрос идёт
     * мимо приложения.
     */
    public static final String FILE = "/file";

    /**
     * Сервер MCP, которым Помощник действует в Локусе (ADR-0054). Пропуск
     * здесь — не сеанс, а токен Реплики в заголовке запроса (ADR-0057):
     * у процесса Помощника сеанса браузера нет, а токен мёртв по концу
     * Реплики. У адреса своя цепочка безопасности, и без токена он
     * отвечает отказом кому угодно.
     */
    public static final String MCP = "/mcp";

    /**
     * Страница разговора с Помощником (design.md assistant-chat, Р1).
     * Разговоры личные и открыты обеим ролям: разграничение — по роли
     * на сервисе ({@code hasAnyRole('TEACHER', 'ADMINISTRATOR')}) и по владельцу
     * в репозитории (ADR-0027).
     */
    public static final String ASSISTANT = "/assistant";

    /**
     * Строка перехода (design.md command-palette, Р1): Ученик, Группа,
     * Задача по номеру и действие из одной строки. Своих данных у неё нет —
     * она читает через сервисы, и граница общего и личного держится там.
     * Адрес короткий: его удобно набрать и руками.
     */
    public static final String JUMP = "/go";

    private Addresses() {
    }
}
