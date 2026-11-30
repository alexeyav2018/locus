# Tasks

Документы `openspec/context/`, которые изменение затрагивает:
`ux-concept.md` (§2 — две раскладки больше не у Учителя, только
у Администратора; §7 — рубрикатор на каркасе; «Правила для новых
экранов», п. 1). Журнал решений не меняется: всё в рамках ADR-0066,
ADR-0042, ADR-0060, ADR-0027. `glossary.md`, `domain-model.md`,
`scenarios.md`, `architecture.md`, `standards.md`, `strategy.md`,
`antipatterns.md` — не затрагиваются. `CLAUDE.md` — «Статус» при
архивации.

## 1. Рубрикатор и чтение библиотеки

- [ ] 1.1 `taxonomy/tree.html` на каркасе (design.md Р2): дерево слева
  (корневой узел Администратора под кнопкой), узел справа в `#card`
  с «К списку», ссылки узлов `up-target="#card"` с `up-history`
  и `aria-current`; формы Администратора — обычная отправка;
  `taxonomy` в `ShellAdvice.WORKSPACE_SECTIONS`; `locus.css` — дерево
  в левой панели.
- [ ] 1.2 `problem/problem.html`, `theory/material.html`,
  `file/viewer.html` — полоса, одна колонка (Р3).
- [ ] 1.3 `dictionary/dictionaries.html` — полоса, одна колонка;
  `dictionaries` в `WORKSPACE_SECTIONS` (Р7).
- [ ] 1.4 Тесты разметки рубрикатора, страницы Задачи, теории, просмотра
  файла и словарей — под новую разметку; новые — узел справа от дерева,
  пустая карточка без узла, у Учителя нет форм правки.
  Проверка: `mvn test -Dtest='Taxonomy*Test,Tree*Test,Theory*Test,Problem*ScreenTest,FileView*Test,Dictionar*Test,ShellAdviceTest,ReturnNavigationTest'`.

## 2. Главная, Помощник, Раздача, ошибка и пароль

- [ ] 2.1 `home.html` — полоса, одна колонка, без нижних «Сменить пароль»
  и «Выйти»; `home` в `WORKSPACE_SECTIONS` (Р4).
- [ ] 2.2 `assistant/page.html` — полоса, одна колонка; `raillink`
  при `refresh` — без подмены (Р5).
- [ ] 2.3 `assignment/batch.html` — сводка слева, Раздача справа;
  `AssignmentController.batch` и отказ удаления кладут сводку (Р6).
- [ ] 2.4 `error.html`, `user/password.html` — полоса у вошедшего,
  без полосы и класса `workspace` у посетителя (Р7).
- [ ] 2.5 Тесты разметки главной, Помощника, Раздачи, ошибок и пароля.
  Проверка: `mvn test -Dtest='Home*Test,Assistant*Test,*Batch*Test,Error*Test,Password*Test,TodaysMeetingsOnHomeTest,EveryPageShowsTheVersionTest'`.

## 3. Проверка

- [ ] 3.1 `TeacherPagesOnWorkspaceTest`: каждый шаблон с `shell :: header`
  — в поимённом списке страниц одного Администратора (Р1).
- [ ] 3.2 `TabletRestBrowserTest` (Р8): альбомная и книжная; полоса
  и отсутствие горизонтальной прокрутки на главной, рубрикаторе,
  странице Задачи и теории, просмотре файла, Помощнике, словарях;
  касание узла — карточка без перезагрузки; «К списку» в книжной;
  «Главная» без перезагрузки, «Помощник» — полной загрузкой; цели
  ≥ 44 px; снимки в `target/tablet/`.
  Проверка: `mvn test -Dtest='Tablet*Test,TeacherPagesOnWorkspaceTest'`.

## 4. Документы и версия

- [ ] 4.1 `ux-concept.md` — по списку в начале; `mvn clean package` зелёный.
- [ ] 4.2 Версия в `pom.xml` — 3.27.0; строка `CHANGELOG.md`: «Главная,
  рубрикатор, Задача, теория, просмотр файла, Помощник и прочие
  страницы Учителя — на каркасе рабочего места».
