# Tasks

## 1. Зона часов из настройки

- [x] 1.1 Ключ `locus.time-zone: Europe/Moscow` с комментарием в `application.yaml`; `TimeConfiguration.clock` строит `Clock.system(zone)` из настройки, комментарий класса обновлён (Р1)
- [x] 1.2 `TestClock` получает зону из той же настройки (Р2); `TestClockTest` — зона тестовых часов равна настроенной
- [x] 1.3 Тест `DisplayTimeZoneTest` при поясе JVM `Europe/Prague` (Р3): время Реплики 16:10 при 13:10 UTC; «сегодня» в 00:30 по Москве — московская дата, и вчерашний по Москве Разговор не показан как сегодняшний; в `ProblemIntakeScreenTest` — «изменён …» у Черновика по настройке; `TimeConfigurationTest` — часы в зоне настройки при пражском поясе JVM до их построения
- [x] 1.4 Документы: `openspec/context/architecture.md`, абзац о бине `Clock`; `CLAUDE.md` — сводка изменения при архивации
- [x] 1.5 Поднять версию в `pom.xml` до 3.46.0 и дописать `CHANGELOG.md`
