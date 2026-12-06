# Tasks

## 1. Исход Реплики с вызовами текстом

- [x] 1.1 Двойник команды: заготовки потока `result-text-calls` (итог success с `<invoke name="mcp__locus__list_topics">` в тексте) и `result-invoke-prose` (итог success, где `invoke` в прозе и в коде), слова `текст-вызовов` и `проза` в `claude-double` и в его шапке
- [x] 1.2 Тесты `TurnRunnerTest` по сценариям «Вызовы инструментов текстом» и «Слово invoke в ответе» — сначала красные
- [x] 1.3 `TurnRunner`: признак Р1 и ветка исхода Р2 перед «готово»; тесты зелёные
- [x] 1.4 Поднять версию в `pom.xml` до 3.54.0 и дописать `CHANGELOG.md`; `mvn clean package` зелёный
