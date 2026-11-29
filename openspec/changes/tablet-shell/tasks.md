# Tasks

Документы `openspec/context/`, которые изменение затрагивает: журнал
решений (ADR-0066 новая, ADR-0041 заменена — сделано в propose);
`ux-concept.md` (§2 «Одна шапка» — две раскладки на время переноса,
§7 — планшет и полоса, правила для новых экранов — каркас рабочего
места, две панели, `up-target`); `architecture.md` (Unpoly в стеке,
Playwright в контейнере рядом с Testcontainers); `glossary.md` —
строка «Каркас рабочего места» с отличием от «Рабочего места Помощника»;
`standards.md` — приём: поведение `locus.js` подключается к вставленным
фрагментам через `enhance(root)`. `CLAUDE.md` — «Статус» и сводка
«Ключевые решения» (ADR-0066 вместо ADR-0041) при архивации.
`domain-model.md`, `scenarios.md`, `strategy.md`, `antipatterns.md` —
не затрагиваются. `openspec/backlog.md` — Задания вычеркнуть из
«Что входит» карточки `tablet-rest` при архивации.

## 1. Unpoly и скрипт, переживающий подмену

- [x] 1.1 `pom.xml`: зависимость `org.webjars.npm:unpoly` (последняя
  версия WebJar, свойство `unpoly.version`); проверить, что в jar есть
  `META-INF/resources/webjars/unpoly/<версия>/unpoly.min.js` (без `dist/`).
- [x] 1.2 Адрес и доступ: `UnpolyResources` отдаёт файл WebJar
  по постоянному `/vendor/unpoly/unpoly.min.js` (каталог версии — из
  `pom.properties` WebJar); `SecurityConfig` — `GET /vendor/**` без входа
  и мимо `PasswordChangeFilter` в общем матчере статики (design.md Р1).
- [x] 1.3 `shell :: head`: `<script>` Unpoly (`/vendor/unpoly/unpoly.min.js`) перед
  `locus.js`, оба `defer`; `<link rel="manifest">`; viewport
  `width=device-width, initial-scale=1, interactive-widget=resizes-content`.
- [x] 1.4 `locus.js`: функция `enhance(root)` — всё поэлементное
  подключение ищет внутри `root`; `enhance(document)` при загрузке
  и `enhance(event.target)` на `up:fragment:inserted`, если есть `window.up`;
  метка от двойного подключения там, где обработчик вешается на элемент.
- [x] 1.5 `TaxonomyScreenTest.noTemplateCarriesAScript`: допустить ровно
  два `<script src>` в каркасе — `locus.js` и Unpoly; тест каркаса
  `ShellScriptsTest`: страница отдаёт путь Unpoly, по нему
  `200` с JavaScript без входа, ссылка на манифест есть.
  Проверка: `mvn test -Dtest='TaxonomyScreenTest,EveryPageShowsTheVersionTest,*Shell*Test'`.

## 2. Каркас рабочего места

- [x] 2.1 `Shell` / `ShellAdvice`: признак «у раздела есть страница
  рабочего места» (набор разделов, сейчас `assignments`).
- [x] 2.2 `shell :: rail`: пункты шапки по ролям, группы общего и личного,
  встроенные `<svg>`-значки с подписью, `aria-current`, имя входа,
  «Выйти»; `up-follow up-target="main"` только у разделов рабочего места.
  Комментарий фрагмента — как пользоваться каркасом и две панели.
- [x] 2.3 `locus.css`: `.workspace` (полоса слева / внизу в книжной и
  до 600 px, прокрутка полосы внутри неё), `.panes` с `container-type`,
  две колонки от 720 px контейнера, одна — по `:has(.card-body)`,
  «К списку» только в однопанельном, `up-current` как `aria-current`;
  `pointer: coarse` — цели не меньше `--tap`; `dvh`.
- [x] 2.4 `static/manifest.webmanifest` и `static/icon.svg`; отдаётся
  с типом `application/manifest+json` (при нужде — сопоставление типа
  в `application.yaml`); service worker не заводится.

## 3. Задания на каркасе

- [ ] 3.1 `AssignmentController.assignment`: в модель — та же сводка
  с отбором из параметров запроса (как у `list`), выбранное Задание;
  логики в контроллере нет — разбор отбора вынести в общий метод,
  которым пользуются оба обработчика (`AssignmentControllerIsThinTest`).
- [ ] 3.2 `assignment/list.html` и `assignment/assignment.html` на каркасе:
  общий фрагмент списка с отбором (GET-форма `up-target=".panes"`),
  ссылки списка с отбором и `up-target="#card"`, `up-nav`; карточка
  `.card-body` с «К списку»; пустая карточка с подсказкой; формы карточки
  `up-submit` с целью `.panes`; «Показать ученику» у каждой Задачи.
- [ ] 3.3 `AssignmentScreenTest` и соседние тесты разметки под новую
  разметку; новые проверки: страница Задания содержит список с тем же
  отбором; чужое Задание — 404 и не в левой панели
  (`AssignmentsAreFilteredByOwnerTest` или новый тест изоляции).
  Проверка: `mvn test -Dtest='Assignment*Test,ShellScriptsTest,TaxonomyScreenTest'`
  (раздел 2 собран без Docker — `ShellScriptsTest` с проверкой манифеста
  ещё не прогонялся).

## 4. Показ условия ученику

- [ ] 4.1 `ProblemController`: `GET /problems/{id}/show` — число страниц
  условия через существующий показ картинками (не больше двадцати),
  возврат `from`; без фильтра по владельцу; несуществующая — 404.
- [ ] 4.2 `problem/show.html`: без шапки и полосы, лента картинок
  `scroll-snap`, «N / M», «Закрыть», подвал версии; стили в `locus.css`.
  Кнопка «Показать ученику» на `problem/problem.html`.
- [ ] 4.3 Тест экрана: обе роли видят показ; нет решения, имён и кнопок
  кроме «Закрыть»; «Закрыть» по `from` и без него; 404.
  Проверка: `mvn test -Dtest='Problem*ScreenTest'`.

## 5. Проверка в эмуляции планшета

- [ ] 5.1 `pom.xml`: `com.microsoft.playwright:playwright` (тест,
  свойство `playwright.version` = 1.65.1, сверить с последней);
  surefire — `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`.
- [ ] 5.2 Тестовая опора `TabletBrowser`: контейнер
  `mcr.microsoft.com/playwright:v<версия>-noble` с `npx playwright run-server`,
  `exposeHostPorts`, `BrowserType.connect`, контексты 1280×800 и 800×1280
  с `hasTouch`, вход формой, снимки в `target/tablet/`.
- [ ] 5.3 `TabletShellBrowserTest`: полоса слева / внизу; нет
  горизонтальной прокрутки на сводке, Задании, показе условия; цели
  касания ≥ 44 px; касание Задания меняет карточку и адрес без
  перезагрузки (метка на `window`); подтверждение удаления в карточке
  после перехода срабатывает; без скрипта — полная страница; одна панель
  в книжной с «К списку».
  Проверка: `mvn test -Dtest=TabletShellBrowserTest`.

## 6. Документы и версия

- [ ] 6.1 `ux-concept.md`, `architecture.md`, `glossary.md`, `standards.md`
  — по списку в начале; `mvn clean package` зелёный.
- [ ] 6.2 Версия в `pom.xml` — 3.22.0; строка `CHANGELOG.md`: «Каркас
  рабочего места для планшета: полоса разделов, две панели с заменой
  карточки без перезагрузки (Unpoly), Задания — первым экраном, показ
  условия ученику, манифест приложения».
