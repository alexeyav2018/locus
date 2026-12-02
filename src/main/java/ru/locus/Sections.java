package ru.locus;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * Раздел полосы по адресу (ADR-0068, design.md foreign-object-card, Р1, Р3).
 *
 * У адреса два раздела. Свой — по пути: {@code /students/5} лежит
 * в «Учениках». Раздел хозяина — тот, в котором страница рисуется:
 * объект, открытый со страницы другого раздела, остаётся в разделе
 * пришедшего. Пришедший адрес — проверенный {@code from}, и у него может
 * быть свой {@code from}: хозяин вычисляется по цепочке до её начала.
 *
 * Не наследуют хозяина входы в раздел — корневые адреса с любым отбором —
 * и страницы, пришедшие с навигаторов (главная, строка перехода)
 * или с раздела вне рабочего места.
 *
 * Чистые функции адреса: в данные не ходят, прав не проверяют.
 */
public final class Sections {

    /** Корневые адреса разделов: вход в раздел, а не открытие объекта. */
    static final Set<String> ENTRIES = Set.of(
            Addresses.STUDENTS, Addresses.GROUPS, Addresses.ASSIGNMENTS, Addresses.WARMUPS,
            Addresses.PROBLEMS, Addresses.SCHEDULE, Addresses.TAXONOMY, Addresses.DICTIONARIES);

    /** Разделы-навигаторы: открытое с них уходит в свой раздел. */
    static final Set<String> NAVIGATORS = Set.of("home", "go");

    /** Обрыв цепочки — сверх предела {@link ReturnTo#MAX_LENGTH}, для верности. */
    static final int MAX_CHAIN = 10;

    private Sections() {
    }

    /**
     * Свой раздел адреса — по пути, а у Работ ещё и по отбору: Работы
     * одного Ученика — часть его карточки, Работы Задания — часть Заданий.
     *
     * @param path  путь адреса без запроса
     * @param query запрос адреса в закодированном виде либо {@code null}
     * @return имя раздела; пустая строка — адрес вне разделов
     */
    public static String of(String path, String query) {
        if (path.equals(Addresses.HOME)) {
            return "home";
        }
        if (path.equals(Addresses.JUMP)) {
            return "go";
        }
        if (path.startsWith(Addresses.TAXONOMY) || path.startsWith(Addresses.THEORY)) {
            return "taxonomy";
        }
        if (path.startsWith(Addresses.PROBLEMS)) {
            return "problems";
        }
        if (path.startsWith(Addresses.DICTIONARIES)) {
            return "dictionaries";
        }
        if (path.startsWith(Addresses.STUDENTS) || path.startsWith(Addresses.MASTERY)) {
            return "students";
        }
        if (path.startsWith(Addresses.WORKS)) {
            return parameter(query, "student") != null ? "students" : "assignments";
        }
        if (path.startsWith(Addresses.GROUPS)) {
            return "groups";
        }
        if (path.startsWith(Addresses.ASSIGNMENTS)) {
            return "assignments";
        }
        if (path.startsWith(Addresses.WARMUPS)) {
            return "warmups";
        }
        if (path.startsWith(Addresses.SCHEDULE)) {
            return "schedule";
        }
        if (path.startsWith(Addresses.USERS)) {
            return "users";
        }
        if (path.startsWith(Addresses.ASSISTANT)) {
            return "assistant";
        }
        return "";
    }

    /**
     * Раздел хозяина: в нём рисуется страница и он отмечен на полосе.
     *
     * @param path  путь адреса без запроса
     * @param query запрос адреса в закодированном виде либо {@code null}
     */
    public static String host(String path, String query) {
        return host(path, query, 0);
    }

    /**
     * Самостоятельная ли страница: хозяин — другой раздел, и страница
     * рисуется в нём без списка своего раздела.
     */
    public static boolean isSolo(String path, String query) {
        return !host(path, query).equals(of(path, query));
    }

    /**
     * Раздел хозяина при возврате, пришедшем не в запросе адреса, — полем
     * формы отклонённого действия.
     *
     * @param from присланный возврат, ещё не проверенный, либо {@code null}
     */
    public static String host(String path, String query, String from) {
        return hostVia(path, of(path, query), from, 0);
    }

    /** Как {@link #isSolo(String, String)}, но с возвратом не из запроса. */
    public static boolean isSolo(String path, String query, String from) {
        return !host(path, query, from).equals(of(path, query));
    }

    /**
     * Куда вести после удаления объекта (design.md foreign-object-card, Р4):
     * со страницы, открытой самостоятельной, — прямо на пришедший адрес,
     * иначе — на список раздела, как прежде. Самостоятельной страница
     * бывает только с проверенным возвратом, поэтому он здесь есть.
     *
     * @param path путь страницы удаляемого объекта либо его действия
     * @param from присланный возврат, ещё не проверенный, либо {@code null}
     * @param list адрес списка раздела для несамостоятельной страницы
     * @return адрес переадресации
     */
    public static String afterRemoval(String path, String from, String list) {
        if (isSolo(path, null, from)) {
            return ReturnTo.location(ReturnTo.safe(from).orElseThrow());
        }
        return list;
    }

    private static String host(String path, String query, int depth) {
        return hostVia(path, of(path, query), parameter(query, "from"), depth);
    }

    private static String hostVia(String path, String own, String sent, int depth) {
        if (ENTRIES.contains(path) || NAVIGATORS.contains(own) || depth >= MAX_CHAIN) {
            return own;
        }
        String from = ReturnTo.safe(sent).orElse(null);
        if (from == null) {
            return own;
        }
        UriComponents came = UriComponentsBuilder.fromUriString(from).build();
        if (came.getPath() == null) {
            return own;
        }
        String cameHost = host(came.getPath(), came.getQuery(), depth + 1);
        if (NAVIGATORS.contains(cameHost) || !ShellAdvice.WORKSPACE_SECTIONS.contains(cameHost)) {
            return own;
        }
        return cameHost;
    }

    /** Первое значение параметра закодированного запроса, раскодированное, либо {@code null}. */
    private static String parameter(String query, String name) {
        if (query == null || query.isEmpty()) {
            return null;
        }
        MultiValueMap<String, String> params = UriComponentsBuilder.newInstance().query(query).build()
                .getQueryParams();
        List<String> values = params.get(name);
        if (values == null || values.isEmpty() || values.get(0) == null) {
            return null;
        }
        return UriUtils.decode(values.get(0), StandardCharsets.UTF_8);
    }
}
