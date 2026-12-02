# Proposal

## Why

Проверка стенда 02.12.2026, версия 3.29.0, после снятия демо-данных:
адрес несуществующей Задачи (`/problems/1`, `/problems/99999`), её
страницы условия (`/problems/1/condition/pages/1`) и несуществующего
теоретического материала (`/theory/1`) отвечает **500** — страницей
«ошибка сервера». Устаревшая ссылка (закладка, ответ Помощника, удалённая
Задача) выглядит поломкой Локуса, журнал стенда копит ложные ошибки.

Причина: `ProblemService.existing` (`ProblemService.java:877`)
и `TheoryService.existing` (`TheoryService.java:293`) бросают
`IllegalArgumentException`, которую на чтении никто не ловит. Личный
контур давно отвечает 404 своими исключениями с
`@ResponseStatus(NOT_FOUND)` (`StudentNotFoundException.java:16`).

## What Changes

- `ProblemNotFoundException` и `TheoryMaterialNotFoundException`
  с `@ResponseStatus(NOT_FOUND)`, бросаемые из `existing`.
- Несуществующая Задача, её страницы и файлы, несуществующий материал
  отвечают своей страницей «не найдено» (404).
- Отказы действий, опирающиеся на «не существует» (формы, инструменты
  Помощника), не меняются: новые исключения — наследники
  `IllegalArgumentException`.

Уровень версии — `PATCH` (дефект): 3.40.1.

## Граница общего и личного

Общее: библиотека без фильтра по владельцу; меняется только ответ
на несуществующий объект.

## Capabilities

### New Capabilities

Нет.

### Modified Capabilities

- `problem-catalog`: несуществующая Задача — «не найдено».
- `theory-materials`: несуществующий материал — «не найдено».

## Impact

`ProblemService`, `TheoryService`, `ProblemController` (упрощается
`shown`), тесты экранов Задачи и теории.
