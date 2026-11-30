## 1. Растровые значки манифеста

- [x] 1.1 `ShellScriptsTest`: каждый значок манифеста отдаётся без входа с объявленным типом, PNG 192 и 512 — своего размера, у каждого PNG есть записи `any` и `maskable`; красный до правки
- [x] 1.2 `static/icon-192.png`, `static/icon-512.png` по рисунку `icon.svg`; манифест — SVG `any` первым, PNG с `any` и `maskable`; `SecurityConfig` — оба адреса без входа
- [x] 1.3 `mvn clean package` зелёный
- [x] 1.4 Поднять версию в `pom.xml` до 3.22.1 и дописать в `CHANGELOG.md` строку из `proposal.md`, раздел «Версия»
