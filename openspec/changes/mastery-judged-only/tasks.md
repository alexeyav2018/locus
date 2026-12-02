# Tasks

## 1. Отбор строк с суждением

- [x] 1.1 `Distribution.judged()` — число ячеек с отметкой; тест в `DistributionTest`, `NoSingleMasteryValueTest` зелёный
- [x] 1.2 `Unjudged` — счёт скрытых Тем, Разделов и Методов, фразы `treeLine()` и `methodLine()` со склонением, пустая фраза при нуле
- [x] 1.3 `MasteryOverview.judgedTree()`, `judgedMethods()`, `unjudged()`, `hasJudgements()` по Р1–Р3 design.md
- [x] 1.4 `MasteryOverviewJudgedTest` (без базы): одна Тема из пяти — одна Тема и её Раздел, «Без отметок: 4 Темы»; Методы только с отметками; Ученик без отметок — пусто; распределения показанных строк прежние; склонение 1/2/5/11/21

## 2. Экран

- [ ] 2.1 `mastery/student.html` и `mastery/parts.html`: дерево и Методы — из отобранных, строки «Без отметок», фраза «Суждений пока нет» у Ученика без отметок; «ячеек нет» снять
- [ ] 2.2 `MasteryOverviewScreenTest`: пустой Раздел не показан, есть «Без отметок»; Ученик без отметок — фраза; прежние проверки чисел и ссылок
- [ ] 2.3 Прогнать тесты `mastery`, `TabletStudentMasteryBrowserTest`, `MasteryIsFilteredByOwnerTest`; поправить затронутые

## 3. Документы и версия

- [ ] 3.1 `openspec/context/ux-concept.md`, раздел 6 — только строки с суждением, скрытое названо числом
- [ ] 3.2 `mvn clean package` зелёный
- [ ] 3.3 Версия 3.41.0 в `pom.xml`, строка в `CHANGELOG.md` из proposal.md
