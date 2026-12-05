# Tasks

## 1. Схема и токен с Разговором

- [x] 1.1 Миграция `0021-conversation-owns-drafts.yaml` (Р2): удалить ход, Реплики, Разговоры, Черновики Задачи и Черновики сборки; колонки `conversation_id` у `problem_draft` и `assembly_draft` пока необязательны (обязательность у `problem_draft` — пункт 2.1); внешние ключи `(conversation_id, user_id)` → `assistant_conversation (id, user_id)` без каскада; подключить в `db.changelog-master.yaml`
- [x] 1.2 `TurnTokens.issue(UserId, AssistantConversationId, Duration)`, `resolve` отдаёт владельца и Разговор; `TurnTokenFilter` кладёт Разговор в `details`; новый `CurrentConversation` (Р1); `TurnRunner` выпускает токен на Разговор Реплики
- [x] 1.3 Тесты, выпускающие токен (`McpClients`, `TurnTokensTest`, `TurnTokenGuardsTheServerTest`, `EveryToolAnswersTheClientTest` и тесты инструментов), — на заведённый Разговор; тест `CurrentConversation`: пусто на странице, Разговор токена в вызове `/mcp`
- [x] 1.4 `mvn clean package` зелёный

## 2. Черновики в пределах Разговора

- [x] 2.1 Набор `0021-problem-draft-conversation-required` — `problem_draft.conversation_id NOT NULL` (раздел 1 оставил колонку необязательной, чтобы сборка была зелёной до записи Разговора репозиторием); `ConversationScope` (`all()`, `of(id)`); `AssemblyDraft` и `ProblemDraft` несут Разговор; `AssemblyDraftRepository` и `ProblemDraftRepository` принимают область во всех чтениях и записях; `deleteByIds` и уборка по сроку — только черновики формы (Р2)
- [x] 2.2 `AssemblyDraftService` и `ProblemDraftService` берут область из `CurrentConversation`; заведение Черновика Задачи и черновика дораспознавания — только в Разговоре (без Разговора — отказ); строки сборки проверяются областью черновика; сохранение Задачи не удаляет файлы Разговора
- [x] 2.3 Снять срок Черновика Задачи: `ProblemDraftService.sweep` по сроку, `clearAll`, `ProblemDraftProperties`, `locus.problem.intake.ttl` в `application.yaml`; `count()` без отсечки по сроку
- [x] 2.4 Старт (Р7): `AssemblyDraftConfiguration` удаляет только черновики формы и файлы рабочей папки без строки; `OwnerIsRequiredByDraftsTest` и `OwnerIsRequiredByProblemDraftsTest` — перечень исключений по новым именам
- [x] 2.5 Тесты: Помощник в Разговоре Б не видит черновика и файла Разговора А (`list_problem_drafts`, `get_problem_draft`, `list_assembly_drafts`, `get_assembly_draft_page`) — тот же отказ, что на несуществующий; строка по файлу другого Разговора отклоняется; `create_problem` и сохранение черновика не удаляют файл Разговора; черновик и файл Разговора на месте после перезапуска (повторный запуск стартовой уборки); черновик формы и файл без строки уходят при старте; прежние тесты срока Черновика Задачи сняты
- [x] 2.6 `mvn clean package` зелёный

## 3. Приём файлов в Разговор

- [x] 3.1 `TurnAttachments.attach(AssistantConversationId, …)`; `AssemblyDraftAttachments` заводит файлы Разговора; `AssistantService.startTurn` находит или заводит Разговор до приёма файлов (Р3)
- [x] 3.2 Тесты: файл первой Реплики — в новом Разговоре; файл второй — в том же; отклонённый файл не оставляет черновиков; `mvn clean package` зелёный

## 4. Удаление Разговора

- [x] 4.1 `ConversationContent` (`held`, `remove`) в `ru.locus.assistant`; ответчик `ConversationDrafts` в `ru.locus.problem` — удаляет Черновики Задачи и файлы Разговора, файлы с диска после фиксации (Р4)
- [x] 4.2 `AgentWorkspaces.forget(UserId, session)` (Р5); двойник команды пишет файл сеанса в раскладке каталога настроек
- [x] 4.3 `AssistantRepository`: удаление Разговора с ходом и Репликами (с владельцем, строка Разговора `for update`); `AssistantService.deleteConversation` и `held` — отказ при идущей Реплике, все ответчики, сеанс после фиксации
- [x] 4.4 Тесты: удаление уносит Реплики, ход, черновики, файлы и сеанс, сохранённая Задача на месте; сеанс другого Разговора остаётся; идущая Реплика — отказ; чужой Разговор — «не найдено» и на месте (`AssistantIsFilteredByOwnerTest`); `mvn clean package` зелёный

## 5. Автоудаление и показ последнего Разговора

- [ ] 5.1 `AssistantRepository.staleConversations(before)` класса ADR-0036 (в `OwnerIsRequiredByAssistantTest` поимённо); настройка `locus.agent.conversation-ttl: 30d`; уборка при открытии `/assistant` и при старте в `AgentStartup` (Р6)
- [ ] 5.2 `AssistantService.conversation`: без названного — с идущей Репликой, иначе последний; правило дня снято (Р8)
- [ ] 5.3 Тесты на `TestClock`: Разговор без Реплик 31 день уходит при открытии `/assistant`, вчерашний на месте и открывается по умолчанию; Разговор, заведённый 40 дней назад с Репликой вчера, на месте; `DisplayTimeZoneTest` и `AssistantConversationsTest` — по новому правилу; `mvn clean package` зелёный

## 6. Страницы

- [ ] 6.1 `assistant/page.html` и `AssistantController`: блок «Удалить разговор» с `data-locus-confirm`, называющим число черновиков и файлов; без кнопки при идущей Реплике; отказ на странице; после удаления — `/assistant` (Р8)
- [ ] 6.2 `ProblemDraftController` и шаблон списка вычитки: Разговор у каждого черновика ссылкой, отбор `?conversation=` с надписью и ссылкой на весь список, чужой Разговор — пустой список (Р9)
- [ ] 6.3 Тесты страниц: подтверждение называет числа; удаление ведёт на `/assistant`; список с двумя Разговорами, отбор, чужой Разговор в параметре; `mvn clean package` зелёный

## 7. Навыки, документы, версия

- [ ] 7.1 Навыки `agent/.claude/skills/problem-intake/SKILL.md` и `problem-text-backfill/SKILL.md` — черновики и файлы этого Разговора, файл листа остаётся после сохранения (Р10); `AgentSkillsNameRegisteredToolsTest` зелёный
- [ ] 7.2 Документы контекста: `glossary.md` (Разговор, Реплика, Черновик Задачи, Черновик сборки), `domain-model.md` (Черновик Задачи и Черновик сборки принадлежат Разговору, ADR-0070), `architecture.md` (настройки: снят `locus.problem.intake.ttl`, добавлен `locus.agent.conversation-ttl`; уборка при старте); `CLAUDE.md` — абзац о `conversation-owns-drafts` и строка ключевых решений с ADR-0070 вместо ADR-0059; `strategy.md`, `scenarios.md`, `ux-concept.md`, `standards.md`, `antipatterns.md` не затрагиваются
- [ ] 7.3 `mvn clean package` зелёный
- [ ] 7.4 Поднять версию в `pom.xml` до 3.49.0 и дописать `CHANGELOG.md` строкой из предложения
