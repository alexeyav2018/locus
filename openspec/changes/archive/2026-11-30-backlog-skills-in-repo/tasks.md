# Tasks

Затрагиваемые документы: `CLAUDE.md`, `openspec/backlog.md` (раздел 1),
`openspec/context/adr/` (новая запись, статус ADR-0062, индекс). Прочие
документы `openspec/context/` не затрагиваются. Версия — без изменения.

## 1. Журнал решений

- [x] 1.1 Записать ADR-0065 «Навыки бэклога живут в репозитории Локуса;
      инструмент батча ставится на машину копией» (`Предложено`),
      у ADR-0062 — `Заменено`, `superseded_by: [65]`
- [x] 1.2 `python3 openspec/context/adr/build_index.py` и `--check` — код 0

## 2. Навыки в репозитории

- [x] 2.1 Скопировать `/projects/locus/skills/backlog-maintenance`
      и `/projects/locus/skills/backlog-batch` в `.claude/skills/`
- [x] 2.2 `backlog-maintenance/SKILL.md`: описание сжать до триггеров;
      пути к проверялке — от корня проекта; §8 «Миграция 1 → 2» вынести
      в `MIGRATION.md` со ссылкой; §10 — перенос копированием каталога
- [x] 2.3 `backlog-batch/SKILL.md`: инструмент первым — подключение,
      конфиг, клон, замок, цикл, «start и run только по слову владельца»;
      интерактивный режим — в `INTERACTIVE.md`, очередь от
      `check_backlog.py --next`, правила проекта из `.claude/backlog-batch/`;
      снять примеры и правила другого проекта
- [x] 2.4 `backlog-batch/bin/backlog-batch`: проверялка из
      `$REPO/.claude/skills/backlog-maintenance/check_backlog.py`
      (переопределение `BACKLOG_CHECK`); `install` копирует инструмент
      в `~/.local/lib/backlog-batch/`, юниты и `~/.local/bin` — на копию;
      `bash -n` проходит

## 3. Маршруты

- [x] 3.1 Хуки `.claude/settings.json` — `$CLAUDE_PROJECT_DIR/.claude/skills/backlog-maintenance/check_backlog.py`
- [x] 3.2 `CLAUDE.md` «Ведение бэклога», раздел 1 `openspec/backlog.md`,
      `.claude/backlog-batch/README.md`, `.claude/backlog-batch/locus-backlog` —
      путь навыка в проекте и ADR-0065

## 4. Машина и проверка

- [x] 4.1 Снять личные ссылки `~/.claude/skills/backlog-*` пользователя
      `claude`; хук `SessionStart` и `check_backlog.py` по пути проекта —
      код 0; `check_backlog.py --next` — `tablet-shell`
- [x] 4.2 `openspec validate backlog-skills-in-repo`
## После слияния — владелец, вне репозитория

Под своей учётной записью: `rm ~/.claude/skills/backlog-maintenance ~/.claude/skills/backlog-batch`;
из `/projects/locus/locus-develop` — `.claude/skills/backlog-batch/bin/backlog-batch install`;
когда ни у кого на машине нет ссылок на `/projects/locus/skills` — убрать её.
У пользователя `claude` ссылка `~/.local/bin/backlog-batch` пока ведёт в общую папку:
`install` здесь упирается в недоступный пользовательский systemd.
