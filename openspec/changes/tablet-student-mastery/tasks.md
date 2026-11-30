# Tasks

Документы `openspec/context/`, которые изменение затрагивает:
`ux-concept.md` (§7 — Ученики, Группы и Владение на каркасе,
переключатель «Карточка | Владение»). Журнал решений не меняется:
всё в рамках ADR-0066, ADR-0011, ADR-0013, ADR-0040, ADR-0042.
`glossary.md`, `domain-model.md`, `scenarios.md`, `architecture.md`,
`standards.md`, `strategy.md`, `antipatterns.md` — не затрагиваются.
`CLAUDE.md` — «Статус» при архивации.

## 1. Ученики

- [x] 1.1 `StudentQuery(withdrawn)` с `link(path)` и `StudentPane(students,
  query)` с `next(id)` в `ru.locus.student`; модульные тесты обоих.
- [x] 1.2 `StudentController`: список и карточка кладут `pane` (отбор
  `withdrawn`), переадресации действий несут отбор и возврат
  (`ReturnTo.carried`); удаление — к списку с отбором.
- [x] 1.3 `student/list.html` — фрагмент `pane(selected, view)` (заголовок,
  переключатель отбора, строки `up-target="#card"`, «Завести Ученика»
  `up-submit` с целью `.panes`) и страница с пустой карточкой;
  `student/student.html` — карточка (переключатель вида, плитки, Группы,
  действия `up-submit`, «Следующий Ученик →»); `students`
  в `ShellAdvice.WORKSPACE_SECTIONS`, `Shell.alias` для полосы.
- [x] 1.4 Тесты разметки: `StudentScreenTest`, `FoldsOnStudentScreenTest`,
  `StudentsAreFilteredByOwnerTest` (чужого нет в левой панели карточки)
  и соседние, что ищут строки этих страниц.
  Проверка: `mvn test -Dtest='Student*Test,*Students*Test,Folds*Test,LessonsAndStudentsScreenTest,AssignmentsOfStudentTest,ShellAdviceTest'`.

## 2. Владение

- [x] 2.1 `MasteryController` — `StudentService`, левая панель
  с отбором `withdrawn`, вид `mastery`.
- [x] 2.2 `mastery/student.html` на каркасе: список слева, карточка —
  переключатель вида, легенда, пробелы, дерево, Методы; «Следующий
  Ученик» на его Владение; `locus.css` — переключатель вида, строки
  Владения и пробелов не ниже `--tap`, числа под полосой на узкой карточке.
- [x] 2.3 Тесты разметки: `MasteryScreenTest`, `MasteryOverviewScreenTest`,
  `MasteryIsFilteredByOwnerTest` (чужого нет в левой панели),
  `NoSingleMasteryValueTest`, `MasteryControllerIsThinTest`.
  Проверка: `mvn test -Dtest='Mastery*Test,NoSingleMasteryValueTest'`.

## 3. Группы

- [x] 3.1 `GroupController` — список слева на странице Группы; `groups`
  в `ShellAdvice.WORKSPACE_SECTIONS` (вместе с переездом шаблонов,
  чтобы полоса не подменяла основную область страницей прежнего каркаса).
- [x] 3.2 `group/list.html` — фрагмент `pane(selected)` и страница с пустой
  карточкой; `group/group.html` — карточка (состав ссылками на Учеников
  с целью `main`, «Изменить состав», имя, удаление — `up-submit`).
- [x] 3.3 Тесты разметки: `GroupScreenTest` и соседние.
  Проверка: `mvn test -Dtest='Group*Test,*Groups*Test'`.

## 4. Проверка в эмуляции планшета

- [x] 4.1 `TabletStudentMasteryBrowserTest`: альбомная и книжная; касание
  Ученика — карточка без перезагрузки; «Владение» и касание другого
  Ученика — его Владение без перезагрузки; «Следующий Ученик» в книжной;
  переименование обновляет строку списка; Группа из списка; цели ≥ 44 px;
  нет горизонтальной прокрутки; снимки в `target/tablet/`.
  Проверка: `mvn test -Dtest='Tablet*Test'`.

## 5. Документы и версия

- [ ] 5.1 `ux-concept.md` — по списку в начале; `mvn clean package` зелёный.
- [ ] 5.2 Версия в `pom.xml` — 3.24.0; строка `CHANGELOG.md`: «Ученики,
  Группы и Владение на каркасе рабочего места: список слева, карточка
  или Владение справа, перебор Учеников без перезагрузки».
