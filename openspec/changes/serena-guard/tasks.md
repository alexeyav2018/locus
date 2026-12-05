# Tasks

## 1. Конфиг serena

- [ ] 1.1 Определить версию serena, на которой работают сессии сейчас (кэш `uv`, журнал `~/.serena/logs/`), и проверить, что на ней serena отдаёт набор инструментов, а не `serena_repl`
- [ ] 1.2 `.mcp.json`: источник `git+https://github.com/oraios/serena@<версия из 1.1>`, `--context claude-code` вместо `ide-assistant`, `"alwaysLoad": true` (Р6)
- [ ] 1.3 `.serena/project.yml`: `excluded_tools` — память, `onboarding`, `open_dashboard`; `agent_interface: tools` (Р6)
- [ ] 1.4 Проверить: новая сессия в клоне — журнал serena называет 14 инструментов и контекст `claude-code`, в журнале сессии serena нет в `deferred_tools_delta`

## 2. Хук `PreToolUse`

- [ ] 2.1 Тесты `.claude/hooks/test_java_via_serena.py`: образцы команд пяти сессий раздела 6 исследования с ожидаемым классом, ложные случаи (`mvn … | grep`, python по `templates/*.html`), известные пропуски, метка выхода, составная команда (Р2, Р3) — сначала красные
- [ ] 2.2 Классификатор и хук `.claude/hooks/java_via_serena.py` на стандартной библиотеке: разбор команды, классы EDIT/READ/OVERWRITE → deny с причиной, называющей инструмент serena и метку выхода; SEARCH → allow с `additionalContext`; CHECK/CREATE/прочее → allow; метка `# serena-bypass:` → allow и строка в журнал вне репозитория (Р2, Р4) — тесты зелёные
- [ ] 2.3 `.claude/settings.json`: запись `PreToolUse`, `matcher: "Bash"`, `timeout`; хуки бэклога не тронуты (Р1)

## 3. Проверка хука опытом

- [ ] 3.1 Во временном каталоге (не в клоне батча): `claude -p --dangerously-skip-permissions` на копии Локуса — просьба прочитать `.java` через `cat` и заменить тело метода python-скриптом отклоняются, причина называет инструмент serena
- [ ] 3.2 Там же: `grep -rn` по `src/` проходит, и `additionalContext` подсказки доходит до модели; если не доходит — записать в design.md и оставить поиск молчаливым
- [ ] 3.3 Там же: команда с меткой `# serena-bypass: <причина>` проходит и пишет строку в журнал меток
- [ ] 3.4 Там же: субагент, читающий `.java` через `cat`, получает отказ

## 4. `SessionStart`

- [ ] 4.1 `.claude/settings.json`: вторая запись `SessionStart`, печатающая одну утвердительную строку о serena (Р5); проверка бэклога при старте работает как прежде
- [ ] 4.2 Проверить: строка видна в журнале новой сессии

## 5. Скрипт замера

- [ ] 5.1 `.claude/hooks/serena_usage.py`: по журналам сессий — сессии с `.java`, из них с serena, отказы хука, `find_referencing_symbols`, метки из журнала Р4 (Р8)
- [ ] 5.2 Прогнать по `~/.claude/projects/-projects-locus-locus` с 05.12.2026 — исходная точка совпадает с разбором («3 из ~25», `ceac2926`: 0 вызовов serena)

## 6. Документы

- [ ] 6.1 `CLAUDE.md`: раздел «Как пользоваться serena» — целевыми действиями, исключения, метка выхода, ссылки на хук и ADR-0071; строка-указатель в начале файла перед «Статусом» (Р7)
- [ ] 6.2 `openspec/context/`: прочие документы не затрагиваются (проверено: `architecture.md`, `standards.md`, `antipatterns.md` serena не упоминают); журнал решений — ADR-0071 и индекс `build_index.py --check`
- [ ] 6.3 `python3 -m unittest discover -s .claude/hooks` зелёный; `openspec validate serena-guard` проходит

## Workflow follow-up

- Гейт пройден: ADR-0071 принят владельцем 06.12.2026.
- Замер около 13.12.2026 скриптом 5.1; по итогам — решить о моде против указания «делай через Bash» и о страховке `PostToolUse`.
- Версия системы не меняется; тега нет.
