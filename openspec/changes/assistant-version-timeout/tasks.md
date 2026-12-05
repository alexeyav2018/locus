# Tasks

## 1. Предел ответа на --version в настройке

- [ ] 1.1 `AgentProperties.versionTimeout` (`@DefaultValue("30s")`), ключ `version-timeout` с комментарием в `application.yaml` (Р1, Р2)
- [ ] 1.2 `AssistantAvailability.check` принимает предел параметром, константа снята, причина называет предел в секундах либо миллисекундах (Р3, Р4); `AvailabilityCheck` передаёт значение из настроек
- [ ] 1.3 Тесты: двойник, отвечающий ~11 с, доступен при умолчании `AgentProperties`; двойник дольше предела 1 с — недоступен, причина называет «1 с»; поправить вызовы в `AssistantAvailabilityTest` и `AvailabilityCheckTest`
- [ ] 1.4 Документы: `openspec/context/architecture.md`, таблица настроек `locus.agent`; `CLAUDE.md` — сводка изменения при архивации
- [ ] 1.5 Поднять версию в `pom.xml` до 3.44.0 и дописать `CHANGELOG.md`
