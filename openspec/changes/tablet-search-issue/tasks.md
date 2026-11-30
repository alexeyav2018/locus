# Tasks

Документы `openspec/context/`, которые изменение затрагивает:
`ux-concept.md` (§7 — поиск и формы выдачи на каркасе). Журнал решений
не меняется: всё в рамках ADR-0066, ADR-0064, ADR-0042, ADR-0060,
ADR-0052, ADR-0027. `glossary.md`, `domain-model.md`, `scenarios.md`,
`architecture.md`, `standards.md`, `strategy.md`, `antipatterns.md` —
не затрагиваются. `CLAUDE.md` — «Статус» при архивации.

## 1. Поиск

- [x] 1.1 `SearchQuery` в `ru.locus.problem` — параметры поиска (узел,
  Методы и способ, Характеристики и способ, Часть, номера) с `link()`
  и `with(problem)`; модульный тест.
- [x] 1.2 `ProblemSearchController`: параметр `problem`, модель —
  `query`, выбранная Задача (`FoundProblem`) и `view` её условия
  (`FilePages.view`), нет такой — пустая карточка; число заданных
  условий для заголовка блока; `problems` в `ShellAdvice.WORKSPACE_SECTIONS`.
- [x] 1.3 `problem/search.html` на каркасе: левая панель — номера,
  «Условия разметки» блоком (раскрыт без условий, способы — сегменты),
  найденное строками `.pickrow` с отметкой и ссылкой `up-target="#card"`,
  полоса выдачи `issue` со счётчиком; карточка — Задача, «Показать
  ученику», «Открыть Задачу», «Решение», картинки условия, «К списку»;
  `locus.css` — `.pickrow`, полоса выдачи; `locus.js` — счётчик `data-picked`.
- [x] 1.4 Тесты разметки: `ProblemSearchScreenTest` (карточка, пустая
  карточка, неизвестная Задача, решения нет рядом), `SearchIsNotFilteredByOwnerTest`,
  `TextlessIsShownTest`, `ReturnNavigationTest`, `ShellAdviceTest`
  и соседние, что ищут строки поиска.
  Проверка: `mvn test -Dtest='ProblemSearch*Test,Search*Test,Textless*Test,ReturnNavigationTest,ShellAdviceTest,MasteryOverviewScreenTest'`.

## 2. Формы выдачи и Разминки

- [x] 2.1 `assignment/form.html` на каркасе: слева Задачи с «Уже выдана»,
  справа форма (срок, охват сегментами, адресат), «← К поиску»; обычный POST.
- [x] 2.2 `warmup/form.html` на каркасе: слева Задачи, справа дата
  и адресат; обычный POST.
- [x] 2.3 Тесты разметки: `AssignmentScreenTest`, `WarmupScreenTest`
  и соседние, что ищут строки форм.
  Проверка: `mvn test -Dtest='Assignment*Test,Warmup*Test,RefusalKeepsInputTest'`.

## 3. Проверка в эмуляции планшета

- [x] 3.1 `TabletSearchIssueBrowserTest`: альбомная и книжная; поиск
  по номерам; касание найденного — карточка без перезагрузки, отметки
  остаются; «Отмечено: N»; «Выдать ДЗ» — форма с отмеченными, выдача
  Ученику; «Провести Разминку» — форма Разминки; цели отметок ≥ 44 px;
  нет горизонтальной прокрутки; снимки в `target/tablet/`.
  Проверка: `mvn test -Dtest='Tablet*Test'`.

## 4. Документы и версия

- [x] 4.1 `ux-concept.md` — по списку в начале; `mvn clean package` зелёный.
- [x] 4.2 Версия в `pom.xml` — 3.25.0; строка `CHANGELOG.md`: «Поиск
  Задач и выдача на каркасе рабочего места: условия и найденное слева,
  Задача справа, отметки крупными целями, формы ДЗ и Разминки на каркасе».
