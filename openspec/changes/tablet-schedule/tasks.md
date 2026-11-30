# Tasks

Документы `openspec/context/`, которые изменение затрагивает:
`ux-concept.md` (§7 — расписание на каркасе). Журнал решений не меняется:
всё в рамках ADR-0066, ADR-0047, ADR-0048, ADR-0042, ADR-0060, ADR-0027.
`glossary.md`, `domain-model.md`, `scenarios.md`, `architecture.md`,
`standards.md`, `strategy.md`, `antipatterns.md` — не затрагиваются.
`CLAUDE.md` — «Статус» при архивации.

## 1. Неделя и Встреча

- [x] 1.1 `ScheduleController`: параметр `week` у Встречи и её действий,
  неделя слева в модели (`LessonService.week`; без `week` — неделя
  фактической даты Встречи), переадресации действий несут `week`
  и `from`; `schedule` в `ShellAdvice.WORKSPACE_SECTIONS`.
- [x] 1.2 `schedule/week.html` на каркасе: фрагмент `pane(week, selected)` —
  заголовок с датами, навигация недель (цель `.panes`), дни с «+ Занятие»
  (цель `#card`), Встречи и «перенесена на» строками `.picklist`
  (цель `#card`, `aria-current` у выбранной); пустая карточка;
  `fragments/meeting.html` — строки выбора; `locus.css` — дни в левой
  панели.
- [x] 1.3 `schedule/meeting.html` на каркасе: «← К списку», Встреча,
  действия под кнопками формами `up-submit` с целью `.panes`, несущими
  `week` и `from`.
- [x] 1.4 Тесты разметки: `ScheduleScreenTest`, `MeetingScreenTest`,
  `MeetingMarksOnScreenTest`, `MeetingActionsTest`, `ReturnNavigationTest`,
  `ShellAdviceTest` и соседние, что ищут строки недели и Встречи; новые —
  неделя слева на Встрече, `week` переживает действие, неделя Встречи
  без `week`, чужой Встречи нет в неделе.
  Проверка: `mvn test -Dtest='Schedule*Test,Meeting*Test,Lesson*Test,TodaysMeetingsOnHomeTest,ReturnNavigationTest,ShellAdviceTest'`.

## 2. Занятие и форма

- [x] 2.1 `ScheduleController`: `week` у карточки Занятия, правки, удаления
  и формы; неделя слева в модели (Занятию — сегодняшняя, форме — неделя
  `date`).
- [x] 2.2 `schedule/lesson.html` и `schedule/form.html` на каркасе:
  карточки справа от недели, формы `up-submit` с целью `.panes`.
- [x] 2.3 Тесты разметки: `LessonScreenTest`, `LessonsAndStudentsScreenTest`,
  `LessonsAreFilteredByOwnerTest`, `RefusalKeepsInputTest` и соседние.
  Проверка: `mvn test -Dtest='Schedule*Test,Meeting*Test,Lesson*Test,Refusal*Test'`.

## 3. Проверка в эмуляции планшета

- [x] 3.1 `TabletScheduleBrowserTest`: альбомная и книжная; касание Встречи —
  карточка без перезагрузки; перенос на другой день недели — неделя слева
  обновлена, та же неделя, без перезагрузки; отмена — пометка в неделе;
  навигация недель; «+ Занятие» — форма справа; цели ≥ 44 px; нет
  горизонтальной прокрутки; снимки в `target/tablet/`.
  Проверка: `mvn test -Dtest='Tablet*Test'`.

## 4. Документы и версия

- [x] 4.1 `ux-concept.md` — по списку в начале; `mvn clean package` зелёный.
- [x] 4.2 Версия в `pom.xml` — 3.26.0; строка `CHANGELOG.md`: «Расписание
  на каркасе рабочего места: неделя слева, Встреча или Занятие справа,
  перенос и отмена Встречи без ухода с недели».
