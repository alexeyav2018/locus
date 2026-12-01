package ru.locus;

import java.util.List;
import ru.locus.user.Role;

/**
 * Действие строки перехода (design.md command-palette, Р3): переход
 * на существующую страницу по слову — «неделя», «новое Занятие»,
 * «выдать ДЗ».
 *
 * Перечисление в коде, а не данные: адреса — адреса системы, меняются
 * вместе с кодом, и что каждый из них отвечает, проверяет
 * {@code JumpScreenTest}. Появился раздел — допишите действие сюда.
 *
 * Роль у действия — удобство, а не права: прямой адрес проверяют
 * сервисы, как у пунктов полосы.
 *
 * @param label    подпись, по которой действие видно и находится
 * @param address  адрес внутри Локуса
 * @param section  раздел полосы, к которому ведёт адрес: по нему
 *                 шаблон решает, менять ли только основную область
 * @param role     кому действие предлагается; {@code null} — обеим ролям
 * @param synonyms прочие слова, по которым действие находится
 */
public enum JumpAction {

    HOME("Главная", Addresses.HOME, "home", null),
    WEEK("Неделя расписания", Addresses.SCHEDULE, "schedule", Role.TEACHER,
            "расписание", "занятия", "встречи", "сегодня"),
    NEW_LESSON("Новое Занятие", Addresses.SCHEDULE + "/lessons/new", "schedule", Role.TEACHER,
            "расписание", "урок"),
    NOT_SUBMITTED("Несданные Задания", Addresses.ASSIGNMENTS + "?notSubmitted=true", "assignments",
            Role.TEACHER, "не сдано", "долги", "дз"),
    ASSIGNMENTS("Задания", Addresses.ASSIGNMENTS, "assignments", Role.TEACHER, "дз", "домашние"),
    ISSUE("Выдать ДЗ", Addresses.PROBLEMS, "problems", Role.TEACHER,
            "задание", "домашнее", "выдача"),
    WARMUP("Провести Разминку", Addresses.PROBLEMS, "problems", Role.TEACHER, "разминка", "новая"),
    WARMUPS("Разминки", Addresses.WARMUPS, "warmups", Role.TEACHER),
    STUDENTS("Ученики", Addresses.STUDENTS, "students", Role.TEACHER, "владение", "выбывшие"),
    GROUPS("Группы", Addresses.GROUPS, "groups", Role.TEACHER, "класс"),
    SEARCH("Поиск Задач", Addresses.PROBLEMS, "problems", null, "библиотека", "найти", "номера"),
    TAXONOMY("Рубрикатор", Addresses.TAXONOMY, "taxonomy", null, "темы", "разделы", "дерево", "теория"),
    DICTIONARIES("Словари", Addresses.DICTIONARIES, "dictionaries", null, "методы", "характеристики"),
    ASSISTANT("Помощник", Addresses.ASSISTANT, "assistant", null, "разговор", "чат"),
    PASSWORD("Сменить пароль", Addresses.PASSWORD_CHANGE, "", null, "пароль"),
    NEW_PROBLEM("Новая Задача", Addresses.PROBLEMS + "/new", "problems", Role.ADMINISTRATOR,
            "завести", "добавить"),
    INTAKE("Вычитка черновиков", Addresses.PROBLEM_INTAKE, "problems", Role.ADMINISTRATOR,
            "черновики", "лист"),
    USERS("Учётные записи", Addresses.USERS, "users", Role.ADMINISTRATOR, "пользователи", "учителя");

    private final String label;
    private final String address;
    private final String section;
    private final Role role;
    private final List<String> synonyms;

    JumpAction(String label, String address, String section, Role role, String... synonyms) {
        this.label = label;
        this.address = address;
        this.section = section;
        this.role = role;
        this.synonyms = List.of(synonyms);
    }

    public String label() {
        return label;
    }

    public String address() {
        return address;
    }

    public String section() {
        return section;
    }

    /** Предлагается ли действие тому, у кого есть или нет этих ролей. */
    boolean offeredTo(boolean teacher, boolean administrator) {
        return role == null
                || (role == Role.TEACHER && teacher)
                || (role == Role.ADMINISTRATOR && administrator);
    }

    /** Находится ли действие по уже нормированной строке. */
    boolean matches(String normalized) {
        if (JumpService.normalize(label).contains(normalized)) {
            return true;
        }
        return synonyms.stream().anyMatch(word -> JumpService.normalize(word).contains(normalized));
    }
}
