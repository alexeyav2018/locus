# Tasks

## 1. Сворачиваемые блоки с памятью

- [ ] 1.1 `SearchQueryTest`: `numberCount()` — число разных номеров, 0 без номеров и при отказе разбора; красный до правки
- [ ] 1.2 `SearchQuery.numberCount()` (Р1); тест зелёный
- [ ] 1.3 `ProblemSearchScreenTest`: блок номеров — `details` с `data-remember`, раскрыт сервером, заголовок «Номера Задач · N» после поиска по номерам; у условий `data-remember` и прежнее правило; красный до правки
- [ ] 1.4 `problem/search.html`: номера — `details.more` с `data-remember="search-numbers"`, условия — `data-remember="search-conditions"`; тест зелёный
- [ ] 1.5 Браузерный тест в `TabletSearchIssueBrowserTest`: свернуть номера, раскрыть условия, поиск, открыть Задачу, «← Назад», перезагрузить — оба блока как оставлены; красный до правки; поправить прежние шаги, вводящие номера
- [ ] 1.6 `locus.js`: запоминание блоков `details[data-remember]` (Р2); тест зелёный
- [ ] 1.7 `mvn clean package` зелёный
- [ ] 1.8 Поднять версию в `pom.xml` до 3.38.0 и дописать `CHANGELOG.md`
