## Why

Навыки `backlog-maintenance` и `backlog-batch`, по которым ведётся
и прогоняется `openspec/backlog.md`, лежат вне репозитория — в общей папке
машины `/projects/locus/skills`, без git, — и подключены ссылками
`~/.claude/skills/backlog-*` ([ADR-0062](../../context/adr/0062-navyk-bekloga-universalnyj-s-nomerom-formata.md)).
Правка метода не попадает в историю, новый клон Локуса на чистой машине
не может вести бэклог без ручной установки, а `backlog-batch` уже
разошёлся с проектом: в нём элементы, пути и команды другого проекта
(`opentest-testlib`, `PhraseRegistry`, `mvn -Pe2e`, Podman), а интерактивный
режим берёт очередь «без ✅ сверху вниз», мимо дуг и статусов
`построено`, `на стенде`, `ждёт условия`, которые учитывает
`check_backlog.py --next`. Владелец (30.11.2026): переложить навыки
в репозиторий и привести их в порядок как навыки Claude.

## What Changes

- **Навыки — в `.claude/skills/` репозитория**: `backlog-maintenance`
  (`SKILL.md`, `check_backlog.py`) и `backlog-batch` (`SKILL.md`,
  `bin/backlog-batch`). Пересматривается место навыка из ADR-0062 —
  новая запись [ADR-0065](../../context/adr/0065-navyki-bekloga-v-repozitorii-proekta.md);
  формат, миграция по согласию и проверялка остаются.
- **`backlog-maintenance` под проект**: короткое описание с триггерами;
  пути к проверялке — от корня проекта; процедура миграции формата 1 → 2
  вынесена в соседний файл `MIGRATION.md`, в основном тексте — ссылка;
  §10 «Перенос в другой проект» — копированием каталога навыка.
- **`backlog-batch` переписан**: основной текст — инструмент (подключение
  проекта, `install`, `start` по слову владельца, конфиг, клон, замок,
  цикл); интерактивный режим оркестратора — в `INTERACTIVE.md`, очередь
  он берёт у `check_backlog.py --next`, правила проекта читает из
  `.claude/backlog-batch/`; всё, что относилось к другому проекту, снято.
- **Инструмент `bin/backlog-batch`**: проверялку берёт из клона батча
  (`$REPO/.claude/skills/backlog-maintenance/check_backlog.py`, переопределяется
  `BACKLOG_CHECK`); `install` кладёт **копию** инструмента
  в `~/.local/lib/backlog-batch/`, юниты и ссылка `~/.local/bin` указывают
  на копию.
- **Маршруты**: хуки `.claude/settings.json` — проверялка по пути
  проекта; `CLAUDE.md` «Ведение бэклога»; раздел 1 `openspec/backlog.md`;
  `.claude/backlog-batch/README.md` и обёртка `locus-backlog`.
- **Машина**: личные ссылки `~/.claude/skills/backlog-*` пользователя
  `claude` снимаются; общая папка `/projects/locus/skills` и ссылки
  пользователя-владельца остаются до его шага (записан в `tasks.md`).

## Capabilities

### New Capabilities

Нет: система не меняется, правятся метод ведения очереди и оснастка
Claude Code. `skip_specs: true`.

### Modified Capabilities

Нет.

## Версия

Без изменения: правятся только документы и оснастка, кода приложения
и дельты спек нет (`standards.md`, раздел «Версии»).

## Impact

- `.claude/skills/backlog-maintenance/`, `.claude/skills/backlog-batch/` — новые.
- `.claude/settings.json`, `.claude/backlog-batch/README.md`,
  `.claude/backlog-batch/locus-backlog`, `CLAUDE.md`, `openspec/backlog.md`
  (раздел 1).
- `openspec/context/adr/`: ADR-0065, у ADR-0062 — `Заменено`, индекс.
- Граница общего и личного: не затрагивает — данных системы изменение
  не касается.
- Вне репозитория: ссылки пользователя `claude`; у владельца — повторный
  `backlog-batch install` из основного клона и снятие своих ссылок.
