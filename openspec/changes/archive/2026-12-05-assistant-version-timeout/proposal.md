# Proposal

## Why

После выкатки 3.43.0 на стенд 05.12.2026 Помощник недоступен с причиной
«команда Claude Code не ответила на --version за 10 с». Команда исправна
и нужной версии, но на стенде (1 vCPU, 2 ГБ) отвечает за ~15 с — и не только
под нагрузкой старта. Предел ожидания зашит константой
`AssistantAvailability.VERSION_TIMEOUT` (`AssistantAvailability.java:31`),
поэтому и повторная проверка при открытии `/assistant`
(`assistant-availability-recheck`) упирается в те же 10 с, а поднять его
можно только новой версией. У учителя на стенде нет Помощника.

Элемент бэклога `assistant-version-timeout`, верхний доступный.

## What Changes

- **Предел ответа на `--version` — настройка** `locus.agent.version-timeout`
  (`application.yaml`, рядом с `time-limit`), стенд меняет её переменной
  окружения `LOCUS_AGENT_VERSION_TIMEOUT` без новой версии.
- **Умолчание поднято с 10 с до 30 с** — вдвое над измеренными на стенде 14,8 с.
- **Причина отказа по пределу называет его значение** из настройки.
- Проверка `--version` остаётся: она держит закреплённую версию.

## Capabilities

### New Capabilities

Нет.

### Modified Capabilities

- `assistant-turns`: предел ответа команды на `--version` задаётся
  настройкой, отказ по пределу называет её значение.

## Версия

MINOR — 3.44.0: есть дельта спек, изменение не крупное и не ломает.

Строка журнала: `assistant-version-timeout` — предел ответа Claude Code
на `--version` вынесен в настройку `locus.agent.version-timeout`
и по умолчанию поднят до 30 с: на медленном стенде Помощник снова доступен.

## Impact

- Код: `AgentProperties` (новое поле `versionTimeout`),
  `AssistantAvailability.check` (предел параметром вместо константы),
  `AvailabilityCheck`; тесты `AssistantAvailabilityTest`,
  `AvailabilityCheckTest`; `application.yaml`.
- Документы: `openspec/context/architecture.md`, таблица настроек
  `locus.agent`.
- Журнал решений: новых записей нет — это настройка, а не решение;
  проверка версии по-прежнему держится на design.md `agent-runner`, Р10.
- Граница общего и личного: не затрагивает — доступность Помощника
  общее состояние приложения, данных и фильтров по владельцу нет.
- Схема базы и данные не меняются. Стенду действий не требуется:
  умолчание 30 с покрывает измеренное.
