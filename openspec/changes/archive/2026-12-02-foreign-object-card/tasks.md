# Tasks

## 1. Раздел хозяина

- [x] 1.1 `SectionsTest`: раздел пути (в том числе `/works?student=` и `/works?assignment=`), хозяин по цепочке из двух и трёх `from`, вход в раздел, навигаторы `home` и `go`, недопустимый `from`, обрыв рекурсии (Р1, Р3)
- [x] 1.2 `Sections` в `ru.locus`: чистые `of(path, query)`, `host(address)`, `isSolo(path, query)`; `ShellAdvice` берёт раздел хозяина и признак `Shell.solo` из него, прежний `sectionOf` снят (Р1)
- [x] 1.3 Отметка полосы: `up-nav="false"` и `data-section` у пунктов, `data-section` у `<main>` во всех шаблонах рабочего места, перенос `aria-current` в `locus.js` на `up:fragment:inserted`; `Shell.alias`, `up-alias` и правила `.raillink.up-current` сняты (Р5)

## 2. Самостоятельный вид карточек

- [x] 2.1 `ForeignObjectCardTest` (MockMvc): по каждому переходу таблицы Context — раздел пришедшего на полосе, нет списка раздела, «← Назад» на `from`; вход в раздел и объект с главной — в своём разделе (Р2, Р3, Р7)
- [x] 2.2 Фрагмент `shell :: solo-back` и класс `.solo-back` в `locus.css`; самостоятельный вид в `student/student.html`, `mastery/student.html`, `group/group.html`, `assignment/assignment.html`, `warmup/warmup.html`, `schedule/lesson.html`, `schedule/meeting.html`; подпись «← Назад» у `problem/problem.html` и `theory/material.html`; ссылки на себя и «Карточка | Владение» несут `from` (Р2)
- [x] 2.3 Ссылки переходов к объекту: `from=${shell.here}`, `up-target="main"`, `up-history="true"` у всех строк таблицы Context (Р6)

## 3. Действия и удаление

- [x] 3.1 `ForeignObjectCardTest`: действие на самостоятельной карточке оставляет её самостоятельной; удаление Ученика, Группы, Задания, Разминки, Занятия ведёт на `from`; отказ в удалении — та же самостоятельная карточка (Р4)
- [x] 3.2 Обработчики удаления `StudentController`, `GroupController`, `AssignmentController`, `WarmupController`, `ScheduleController`, `ProblemController`, `TheoryController`: на самостоятельной странице — прямо на `from` через `ReturnTo.location` (Р4)
- [x] 3.3 `ForeignObjectCardIsolationTest`: чужие Ученик, Группа, Задание, Разминка, Занятие с `from` своей страницы — 404; Задача и теория — без фильтра по владельцу

## 4. Браузерная проверка, документы, версия

- [x] 4.1 `TabletForeignCardBrowserTest` (1280×800 и 800×1280): Ученик из Группы и Задача из Задания без перезагрузки, полоса на разделе пришедшего, левой панели нет, «← Назад» возвращает; прежние браузерные тесты отметки полосы — по `aria-current` (Р5, Р7)
- [x] 4.2 `openspec/context/ux-concept.md`: правило самостоятельной карточки в «Правилах для новых экранов» и в разделе 10; `CLAUDE.md` и прочие документы `openspec/context/` — сводка решения при архивации
- [x] 4.3 `mvn clean package` зелёный; поднять версию в `pom.xml` до 3.40.0 и дописать `CHANGELOG.md` строкой из предложения
