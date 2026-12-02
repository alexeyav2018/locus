# Proposal

## Why

Выкатка 3.41.0 на стенд 02.12.2026 первой попыткой не прошла: сборка
в `locus-deploy` упала на `TabletRestBrowserTest` — контейнер Playwright
не дождался строки «Listening on». Причина в оснастке: контейнер
`mcr.microsoft.com/playwright:v<версия>-noble` стартует командой
`npx -y playwright@<версия> run-server …`
(`src/test/java/ru/locus/TabletBrowser.java:68-77`), а npm-пакета
`playwright` в образе нет — `npx` качает его из реестра при каждом старте
контейнера. Доступ к реестру с машины сборки плавающий, и любой сбой сети
ломает сборку, выкатку и прогон батча под видом падения теста.

Элемент бэклога `playwright-image-offline`, верхний доступный.

## What Changes

- Свой тестовый образ поверх официального с установленным пакетом:
  `src/test/resources/playwright/Dockerfile` — `FROM
  mcr.microsoft.com/playwright:v${PLAYWRIGHT_VERSION}-noble` и
  `RUN npm install -g playwright@${PLAYWRIGHT_VERSION}`.
- `TabletBrowser` собирает его через `ImageFromDockerfile` с постоянным
  именем `locus-playwright:<версия>` и без удаления по выходу; Docker хранит
  образ и слой установки между запусками. Контейнер стартует
  `playwright run-server …` без `npx` и без сети.
- Таймаут старта контейнера — короткий: ждать скачивания больше нечего.
- `architecture.md` (раздел о проверке раскладки под планшет) — новый
  способ запуска сервера браузера.

## Capabilities

### New Capabilities

Нет.

### Modified Capabilities

Нет — меняется только тестовая оснастка (`skip_specs: true`).

## Версия

PATCH — 3.41.1: исправление без дельты спек.

Строка журнала: `playwright-image-offline` — браузерные тесты больше
не скачивают пакет Playwright из npm при каждом запуске; сеть нужна только
при первой сборке тестового образа на машине.

## Impact

- Тесты: `src/test/java/ru/locus/TabletBrowser.java`, новый
  `src/test/resources/playwright/Dockerfile`.
- Документы: `openspec/context/architecture.md`.
- Граница общего и личного: не затрагивает — тестовая оснастка.
- Журнал решений: новых записей нет. Код приложения, схема базы и данные
  не меняются.
