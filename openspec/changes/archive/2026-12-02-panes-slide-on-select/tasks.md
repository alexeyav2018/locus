# Tasks

## 1. Полоса загрузки вне сетки каркаса

- [x] 1.1 Браузерный тест в `TabletStudentMasteryBrowserTest`: при задержанном ответе на выбор Ученика полоса загрузки видна вверху, `position: fixed`, `.panes` не меняет положения и ширины (Р3); убедиться, что он красный до правки
- [x] 1.2 `locus.css`: правила `up-progress-bar` (цвет `--primary`) и `.up-focus-hidden:focus-visible` из `unpoly.css` (Р1, Р2); тест зелёный
- [x] 1.3 `openspec/context/standards.md`, «Интерфейс»: `unpoly.css` не подключается, нужные правила — в `locus.css`, переносятся вместе с возможностью
- [x] 1.4 Поднять версию в `pom.xml` до 3.32.0 и дописать `CHANGELOG.md`
