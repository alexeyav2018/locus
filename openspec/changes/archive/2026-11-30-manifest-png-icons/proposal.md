## Why

Владелец 30.11.2026 на Android-планшете (версия 3.22.0): Chrome предлагает
«Установить», но отвечает «это приложение нельзя установить», и Локус
открывается только вкладкой с адресной строкой. Манифест
(`static/manifest.webmanifest`) называет единственный значок — `/icon.svg`
с `"sizes": "any"`; растровых значков 192×192 и 512×512, которых Chrome
на Android ждёт для установки, нет. Дефект `tablet-shell`, класс **Т**.

## What Changes

- `static/icon-192.png` и `static/icon-512.png` — растровые значки того же
  рисунка, что `icon.svg` (градиент и белая «L»).
- Манифест: `icon.svg` остаётся первым с `purpose: "any"`; PNG 192 и 512
  перечислены дважды — с `purpose: "any"` и с `purpose: "maskable"`.
- `SecurityConfig`: значки PNG отдаются без входа, как манифест и SVG.
- `ShellScriptsTest`: каждый значок манифеста отдаётся без входа с типом,
  объявленным в манифесте, а PNG — своего размера.
- Не меняются: режим окна, `start_url`, отсутствие service worker
  (спека `interface-navigation`, «Манифест приложения без service worker»).

## Capabilities

### New Capabilities

Нет.

### Modified Capabilities

Нет: требование спеки `interface-navigation` о манифесте с режимом
отдельного окна уже есть, изменение доводит код до него. Состав значков
спека не называет. Дельты спек нет, в `.openspec.yaml` стоит
`skip_specs: true`.

## Версия

`PATCH` — исправление без дельты спек (standards.md, «Версии»):
3.22.0 → 3.22.1. Строка журнала: «`manifest-png-icons` — растровые значки
192 и 512 в манифесте: Chrome на Android устанавливает Локус отдельным
окном».

## Impact

- `src/main/resources/static/` — два PNG, правка манифеста.
- `src/main/java/ru/locus/security/SecurityConfig.java` — два адреса
  без входа.
- `src/test/java/ru/locus/ShellScriptsTest.java` — проверка значков.
- Решений журнала не принимает и не пересматривает.
- Граница общего и личного: не затрагивает — статические файлы без данных.
- Документы `openspec/context/` и `CLAUDE.md` не затрагиваются.
