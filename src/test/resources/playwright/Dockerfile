# Браузер для браузерных тестов (TabletBrowser): официальный образ Playwright
# с уже установленным npm-пакетом playwright, чтобы сервер браузера стартовал
# без npx и без сети. Версию передаёт TabletBrowser из playwright.version
# в pom.xml — единственного источника версии клиента и образа.
ARG PLAYWRIGHT_VERSION
FROM mcr.microsoft.com/playwright:v${PLAYWRIGHT_VERSION}-noble
ARG PLAYWRIGHT_VERSION
RUN npm install -g playwright@${PLAYWRIGHT_VERSION} && npm cache clean --force
