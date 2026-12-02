## 1. Ответ «не найдено»

- [x] 1.1 Тест: `GET /problems/{нет}`, `/problems/{нет}/condition/pages/1`, `/theory/{нет}` — 404 со страницей «не найдено»; отказ действия формы над несуществующей Задачей — прежний; красный до правки
- [x] 1.2 `ProblemNotFoundException`, `TheoryMaterialNotFoundException` (Р1), бросаются из `existing`; `ProblemController.shown` без перехвата (Р2); тест зелёный
- [x] 1.3 `mvn clean package` зелёный
- [x] 1.4 Поднять версию в `pom.xml` до 3.40.1 и дописать `CHANGELOG.md`
