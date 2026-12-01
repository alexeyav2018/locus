# Tasks

## 1. Схема перенаправления за прокси

- [x] 1.1 Тест `ForwardedSchemeTest` настоящим HTTP: перенаправление закрытой страницы на вход с `X-Forwarded-Proto: https` несёт `Location` со схемой `https`, без заголовка — `http` (Р3); убедиться, что он красный до правки
- [x] 1.2 `application.yaml`: `server.forward-headers-strategy: native` с комментарием (Р1, Р2); тест зелёный
- [x] 1.3 Документы: `openspec/context/architecture.md`, раздел «Развёртывание» — приложение читает `X-Forwarded-*` от прокси из внутренних сетей; прочие документы контекста не затрагиваются
- [x] 1.4 Поднять версию в `pom.xml` до 3.30.0 и дописать `CHANGELOG.md`
