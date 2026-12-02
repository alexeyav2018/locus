# Tasks

## 1. Образ Playwright без скачивания

- [ ] 1.1 `src/test/resources/playwright/Dockerfile`: `ARG PLAYWRIGHT_VERSION`, `FROM mcr.microsoft.com/playwright:v${PLAYWRIGHT_VERSION}-noble`, `RUN npm install -g playwright@${PLAYWRIGHT_VERSION}` (Р1, Р2)
- [ ] 1.2 `TabletBrowser`: образ `ImageFromDockerfile("locus-playwright:<версия>", false)` с аргументом сборки, команда `playwright run-server …` без `npx`, таймаут старта — минута (Р1, Р3); комментарии класса и `pom.xml` — новый способ
- [ ] 1.3 Проверка: `mvn test -Dtest=TabletRestBrowserTest` проходит дважды; контейнер из образа поднимает сервер с `--network none`
- [ ] 1.4 `openspec/context/architecture.md` — раздел о проверке раскладки под планшет: свой образ вместо `npx`
- [ ] 1.5 Поднять версию в `pom.xml` до 3.41.1 и дописать `CHANGELOG.md`
