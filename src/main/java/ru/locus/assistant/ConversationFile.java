package ru.locus.assistant;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Файл Разговора в панели файлов и в его просмотре (design.md
 * assistant-three-panes, Р7; conversation-file-viewer, Р3).
 *
 * <p>Где отдаются страницы файла, знает область, хранящая файлы: она
 * передаёт основу адреса, к которой приписывается номер страницы.
 * Страница Помощника адресов не собирает.
 *
 * @param number       сквозной номер файла в Разговоре
 * @param name         имя файла, как его загрузил учитель
 * @param pages        сколько в нём страниц
 * @param pagesAddress основа адреса страницы картинкой — адрес без номера
 *                     страницы, с косой чертой на конце
 */
public record ConversationFile(int number, String name, int pages, String pagesAddress) {

    /** Адрес первой страницы картинкой — миниатюра в панели файлов. */
    public String preview() {
        return page(1);
    }

    /** Адреса всех страниц картинками по порядку — столбец просмотра. */
    public List<String> pageAddresses() {
        return IntStream.rangeClosed(1, pages).mapToObj(this::page).toList();
    }

    private String page(int page) {
        return pagesAddress + page;
    }
}
