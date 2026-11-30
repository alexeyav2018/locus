# Tasks

Документы `openspec/context/`, которые изменение затрагивает:
`ux-concept.md` (§7 — приём Работ и Разминка на каркасе, сегменты выбора;
правила для новых экранов — радиогруппа по строке `имя-<i>`, `.choices`).
Журнал решений не меняется: всё в рамках ADR-0066, ADR-0011, ADR-0042.
`glossary.md`, `domain-model.md`, `scenarios.md`, `architecture.md`,
`standards.md`, `strategy.md`, `antipatterns.md` — не затрагиваются.
`CLAUDE.md` — «Статус» при архивации.

## 1. Разбор форм и сегменты

- [x] 1.1 `Mark.fromForm(topics, methods, statusAt)` и
  `Outcome.fromForm(problems, outcomeAt)` — значение по номеру строки
  (`IntFunction<String>`), отсутствие — пусто; прежние перегрузки
  с массивом значений снять, их тесты разбора перевести.
- [x] 1.2 Контроллеры (`StudentWorkController`, `WarmupController`)
  читают `status-<i>` и `outcome-<i>`.
- [x] 1.3 `fragments/mastery-cells.html` — сегменты `.choices`
  с `status-<i>`; `locus.css` — `.choices` (цель `--tap`, выбранное
  через `:has(:checked)`, видимый фокус, перенос ряда).

## 2. Экран приёма и Работы Ученика

- [x] 2.1 `AssignmentScreen.render(id, selected, model)` — выбранная Задача
  (её нет в составе — пустая карточка), следующая; `redirectTo(id, problem)`;
  `StudentWorkController` — `problem` на GET, переадресация после действий
  на Задачу с `from`, отказы и предел загрузки — с выбранной Задачей.
- [x] 2.2 `work/assignment.html` на каркасе: левая панель (шапка Задания,
  Задачи с состоянием, `up-target="#card"`), карточка (Задача,
  «Показать ученику», форма приёма открыта либо Работа с открытым
  «Вердикт и владение», «Файлы» и «Удаление» по кнопке, вердикт
  сегментами, «Следующая Задача»), формы `up-submit` с целью `.panes`.
- [x] 2.3 `work/list.html` на каркасе: Работы слева, пустая карточка,
  ссылки на Задачу с `attach` у Работы без файла, `up-target="main"`.
- [x] 2.4 Тесты разметки: `WorkScreenTest` и соседние (`WorksAreFilteredByOwnerTest`,
  `StudentWorkAccessTest`, `UploadLimitTest`, `FileViewerScreenTest`,
  `Mastery*Test`, `RefusalKeepsInputTest`, `ReturnNavigationTest`) — адреса
  с `problem`, имена `status-<i>`, состояние в списке, «Следующая Задача».
  Проверка: `mvn test -Dtest='Work*Test,*Works*Test,StudentWork*Test,UploadLimitTest,Mastery*Test,RefusalKeepsInputTest,ReturnNavigationTest'`.

## 3. Разминки

- [ ] 3.1 `WarmupController`: страница Разминки кладёт список с отбором
  `student`; ссылки и переадресации несут отбор; `warmups`
  в `ShellAdvice.WORKSPACE_SECTIONS`.
- [ ] 3.2 `warmup/list.html` — фрагмент `pane(selected)` и страница
  со списком и пустой карточкой; `warmup/warmup.html` — карточка: Задачи
  с «Показать ученику», участники блоками (единственный раскрыт), итоги
  сегментами `outcome-<i>`, формы `up-submit`.
- [ ] 3.3 Тесты разметки: `WarmupScreenTest` и соседние — имена
  `outcome-<i>`, список слева с отбором, чужая Разминка — 404 и не в списке.
  Проверка: `mvn test -Dtest='Warmup*Test,Mastery*Test,ShellAdviceTest'`.

## 4. Проверка в эмуляции планшета

- [ ] 4.1 `TabletWorksWarmupBrowserTest`: альбомная и книжная; приём без
  перезагрузки (касание Задачи, приём без файла с вердиктом и отметкой,
  состояние в списке, «Следующая Задача»); Разминка — итоги и отметка
  без перезагрузки; сегменты ≥ 44 px; нет горизонтальной прокрутки;
  снимки в `target/tablet/`.
  Проверка: `mvn test -Dtest='Tablet*Test'`.

## 5. Документы и версия

- [ ] 5.1 `ux-concept.md` — по списку в начале; `mvn clean package` зелёный.
- [ ] 5.2 Версия в `pom.xml` — 3.23.0; строка `CHANGELOG.md`: «Приём Работ
  и Разминки на каркасе рабочего места: Задачи списком слева, Работа справа,
  вердикт, итоги и ячейки Владения — крупными кнопками, показ условия
  ученику с этих экранов».
