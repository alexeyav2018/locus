# Tasks

Документы `openspec/context/`, которые изменение затрагивает:
`glossary.md` (Черновик Задачи — бывает черновиком дораспознавания,
привязанным к Задаче без текста), `domain-model.md` (Черновик Задачи
ссылается на Задачу библиотеки, каскад при её удалении),
`architecture.md` (инструменты Помощника — `create_backfill_draft`,
навык дораспознавания). Журнал решений — новых записей нет (design.md,
Р1–Р9 — сочетание ADR-0055, ADR-0059 и `problem-text`).
`ux-concept.md`, `antipatterns.md`, `scenarios.md`, `strategy.md`,
`standards.md` — не затрагивают. `openspec/backlog.md`: строка
`backfill-skill` — «построено» при архивации (признак готовности —
сеанс учителя). `CLAUDE.md` — статус при архивации.

## 1. Схема, запись и репозиторий

- [x] 1.1 Миграция `0020-problem-backfill.yaml` (подключить в
      `db.changelog-master`): `problem_draft.problem_id bigint null`,
      внешний ключ на `problem(id)` с `on delete cascade`, индекс;
      комментарий колонки (design.md Р1, Р8); проверка —
      `MigrationsOnStartupTest` зелёный
- [x] 1.2 `ProblemDraft` — поле `Optional<ProblemId> problem`
      (привязка); все места, строящие запись, — через
      `find_referencing_symbols`
- [x] 1.3 `ProblemDraftRepository`: `create` принимает привязку
      (`ProblemId` или `null`), `COLUMNS` и `row` читают её; `write`
      её не трогает; тест в `ProblemDraftRepositoryTest` — привязка
      записана и читается, запись содержимого её не меняет, удаление
      Задачи уносит черновик

## 2. Сервис

- [x] 2.1 `ProblemService.requireTextWritable(ProblemId)` — начало
      `writeText` (есть, не заморожена, текста нет), вынесенное
      и вызываемое из `writeText` (Р3)
- [x] 2.2 `ProblemDraftService.createBackfill(ProblemId, content,
      editor)` — `requireTextWritable`, содержимое только тексты
      и сомнения; `check` у привязанного черновика отклоняет разметку,
      Часть, строки и новые Методы (Р2) — и при заведении, и в `write`
- [x] 2.3 `save` у привязанного: `TEXT` — удалить черновик и
      `writeText(problem, strip, strip)`, вернуть номер той же Задачи;
      `SNAPSHOT` — отказ (Р4)
- [x] 2.4 `evidence` у привязанного — картинки нынешних PDF Задачи
      из хранилища (Р5)
- [x] 2.5 Тесты сервиса (`ProblemBackfillDraftTest`): заведение
      у Задачи без текста; отказы — текст есть, заморожена, Учитель
      без роли Администратора; разметка в черновике отклоняется;
      сохранение пишет текст, прежние PDF — Улики байт в байт, номер
      и разметка прежние, новой Задачи нет; выдана после заведения —
      отказ, черновик цел; снимком — отказ; Улика — страницы PDF Задачи

## 3. Страница вычитки и список

- [x] 3.1 `ProblemDraftController`: модель знает привязанную Задачу;
      сохранение привязанного ведёт в список с `written=` (Р6), список
      показывает «Записан текст Задаче № N» ссылкой
- [x] 3.2 `problem/intake.html`: «Текст Задачи № N» ссылкой с `from`,
      без закладки Разметка, без строк сборки и подсказки про Рамки,
      без «Сохранить снимком», кнопка «Записать текст Задаче»;
      `problem/intake-list.html` — пометка номером Задачи
- [x] 3.3 Тесты страницы (в духе `ProblemIntakePageTest`): вычитка
      рядом с PDF Задачи, нет Разметки и снимка, запись ведёт
      в список с надписью, последний черновик — в Разговор, пометка
      в списке (`ProblemBackfillScreenTest`)

## 4. Инструменты Помощника

- [x] 4.1 `ProblemDraftTools`: `create_backfill_draft(number,
      condition_text, solution_text, doubts)`; `problem` (номер или
      `null`) в `Summary` и `Detail` (Р7)
- [x] 4.2 `ProblemTools`: `has_text` в `Found` и `Detail`
- [x] 4.3 Тесты инструментов: дораспознавание инструментом
      и сохранение, отказ «текст уже есть», отказ в правах Учителю,
      `has_text` в поиске; `EveryToolAnswersTheClientTest` зелёный
      с новым инструментом

## 5. Навык Помощника

- [x] 5.1 `agent/.claude/skills/problem-text-backfill/SKILL.md` (Р9):
      условие срабатывания, по одной Задаче с подтверждением, отбор
      `has_text: false` по Теме, отказы пересказать и остановиться,
      ссылка на вычитку Markdown-ссылкой, условия в чат не переписывать
- [x] 5.2 `agent/CLAUDE.md`: импорт навыка в разделе «Навыки», строка
      про дораспознавание в «Разметке Задачи»;
      `AgentSkillsNameRegisteredToolsTest` зелёный

## 6. Документы, версия и приёмка

- [ ] 6.1 `glossary.md`, `domain-model.md`, `architecture.md` — по списку
      в начале файла
- [ ] 6.2 `mvn clean package` зелёный
- [ ] 6.3 Поднять версию в `pom.xml` до 3.42.0 и дописать в
      `CHANGELOG.md` строку из proposal.md, раздел «Версия»

## Workflow follow-up

- Архивация: новых записей журнала нет; строка бэклога — «построено»;
  `CLAUDE.md` — статус.
