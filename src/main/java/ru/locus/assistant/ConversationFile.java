package ru.locus.assistant;

/**
 * Файл Разговора в панели файлов (design.md assistant-three-panes, Р7).
 *
 * @param number  сквозной номер файла в Разговоре
 * @param name    имя файла, как его загрузил учитель
 * @param pages   сколько в нём страниц
 * @param preview адрес первой страницы картинкой
 */
public record ConversationFile(int number, String name, int pages, String preview) {
}
