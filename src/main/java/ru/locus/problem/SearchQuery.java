package ru.locus.problem;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.web.util.UriComponentsBuilder;
import ru.locus.Addresses;

/**
 * Поиск так, как он пришёл в адресе экрана {@code /problems}: условия
 * разметки ({@link ProblemFilter}) либо номера Задач (ADR-0064) — одно
 * из двух. Им экран на каркасе рабочего места собирает свои ссылки
 * (design.md tablet-search-issue, Р1): строка найденного открывает Задачу
 * справа тем же адресом поиска с {@code problem}, «К списку» — тем же
 * адресом без неё. Шаблон адресов не склеивает.
 *
 * <p>Это разбор запроса, а не условие сервиса: отбирает
 * {@link ProblemService}. Владельца у поиска нет — библиотека общая.
 *
 * @param filter  условия разметки; при поиске по номерам — пустой
 * @param numbers номера Задач как введены либо {@code null}
 */
public record SearchQuery(ProblemFilter filter, String numbers) {

    public SearchQuery {
        filter = filter == null ? ProblemFilter.empty() : filter;
    }

    /** Поиск по условиям разметки. */
    public static SearchQuery of(ProblemFilter filter) {
        return new SearchQuery(filter, null);
    }

    /** Прямой выбор по номерам: условия разметки при нём не действуют. */
    public static SearchQuery ofNumbers(String numbers) {
        return new SearchQuery(ProblemFilter.empty(), numbers);
    }

    /** Искали ли по номерам. */
    public boolean byNumbers() {
        return numbers != null;
    }

    /**
     * Сколько условий разметки задано — заголовок свёрнутого блока условий
     * называет его, чтобы не прятать, чем отобран результат (design.md, Р3).
     */
    public int conditions() {
        int count = 0;
        if (filter.node() != null) {
            count++;
        }
        if (!filter.methods().isEmpty()) {
            count++;
        }
        if (!filter.characteristics().isEmpty()) {
            count++;
        }
        if (filter.part() != null) {
            count++;
        }
        return count;
    }

    /**
     * Сколько разных номеров в поиске по номерам — заголовок блока номеров
     * называет их, как заголовок условий называет условия (design.md
     * search-blocks-remember, Р1). Без номеров и при отказе разбора — ноль:
     * отказ показан строкой над формой.
     */
    public int numberCount() {
        if (numbers == null) {
            return 0;
        }
        try {
            return ProblemNumbers.parse(numbers).values().size();
        } catch (IllegalArgumentException refusal) {
            return 0;
        }
    }

    /** Адрес этого поиска без выбранной Задачи. */
    public String link() {
        return builder().encode(StandardCharsets.UTF_8).build().toUriString();
    }

    /** Адрес этого поиска с выбранной Задачей справа. */
    public String with(ProblemId problem) {
        return builder().queryParam("problem", problem.value())
                .encode(StandardCharsets.UTF_8).build().toUriString();
    }

    private UriComponentsBuilder builder() {
        UriComponentsBuilder address = UriComponentsBuilder.fromPath(Addresses.PROBLEMS);
        if (numbers != null) {
            return address.queryParam("numbers", numbers);
        }
        if (filter.node() != null) {
            address.queryParam("node", filter.node().value());
        }
        if (!filter.methods().isEmpty()) {
            address.queryParam("method", values(filter.methods().stream().map(id -> id.value()).toList()));
            address.queryParam("methodMode", filter.methodMode().name());
        }
        if (!filter.characteristics().isEmpty()) {
            address.queryParam("characteristic",
                    values(filter.characteristics().stream().map(id -> id.value()).toList()));
            address.queryParam("characteristicMode", filter.characteristicMode().name());
        }
        if (filter.part() != null) {
            address.queryParam("part", filter.part().name());
        }
        return address;
    }

    private static Object[] values(List<Long> ids) {
        return ids.toArray();
    }
}
