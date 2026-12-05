# serena вместо Bash в режимах bypass и auto: исследование

Дата: 06.12.2026. Источник: поручение управляющей сессии после разбора
сессии батча `ceac2926` (56 Bash-команд по `.java`, ни одного вызова serena).
Прочитаны документация Claude Code (code.claude.com, 06.12.2026), changelog
Claude Code (`anthropics/claude-code`, `CHANGELOG.md`, верх — 2.1.337),
объявления типов модов (`mods/types/claude-code.d.ts`), исходники serena
(`oraios/serena`, коммит `ea2578fd`, 04.12.2026). Опыты проведены на этой
машине в песочнице `$SCRATCH/hooktest` (Claude Code 2.1.337, подписка Max,
без managed settings); журналы батча `~/.claude/projects/-projects-locus-locus/`
только прочитаны. `$SCRATCH` — временный каталог сессии исследования
(`/tmp/claude-1000/-projects-locus-locus-develop/e753e249-…/scratchpad`); он
временный, поэтому существенное из скриптов (`guard_heur.py`, `mcpprobe.py`,
мод) пересказано здесь.

Это **заметка исследования**, а не документ контекста: смысл она не задаёт.
Меры отсюда входят в систему обычным циклом: карточкой бэклога и `/opsx:propose`.
Настройки Claude Code, `.mcp.json`, `CLAUDE.md` и навык батча этой заметкой
не менялись.

Пометки: **[У]** — установлено, источник приложен; **[В]** — вероятно, есть
косвенные данные; **[Н]** — не проверено.

## 0. Коротко

- **[У]** Указание «читай `cat`, ищи `grep`, правь `sed` и скриптами» — это
  вложение `auto_mode` с полями `bashFirst: true`, `bashFirstSteer: "relaxed"`,
  `steerOnly: true`. Оно приходит и в bypass («While bypass permissions mode is
  active»), и в auto («While auto mode is active»), во **всех** 30 последних
  сессиях батча. Ни документация, ни changelog его не описывают, настройки
  или переменной, которая его выключает, нет. `CLAUDE_CODE_DISABLE_FEATURE_FLAGS=1`
  его не убирает (опыт, раздел 1). У Haiku в `-p` его не было.
- **[У]** Его можно **переписать модом**: хук `prompt.attachment` с отбором
  `{type: 'auto_mode'}` заменил текст, и модель увидела наш вместо исходного
  (опыт). Мод подключается `--plugin-dir` или переменной
  `CLAUDE_CODE_PLUGIN_DIRS` из окружения оболочки. Из `env` проектного
  `settings.json` и через `enabledPlugins` проекта он в `-p` не загрузился.
  Оговорка: где грузится встроенный страж `sec-default` (вход Team/Enterprise
  или managed settings), хуки `prompt.attachment` пользовательских модов
  не выполняются.
- **[У]** `PreToolUse`-хук с `permissionDecision: "deny"` **соблюдается** при
  `claude -p --dangerously-skip-permissions`: команда `cat src/Foo.java`
  не выполнилась, модель получила причину отказа (опыт). `permissions.deny`
  тоже действует в bypass, это и в документации, и в опыте. Хуки проекта
  срабатывают и в субагентах, по документации.
- **[У]** Отложенную загрузку для одной serena снимает `"alwaysLoad": true`
  в её записи `.mcp.json`. Это работает для stdio. Старт ждёт её не дольше
  `MCP_CONNECT_TIMEOUT_MS` (5 с по умолчанию). serena из `uvx` отвечает
  на `tools/list` через ≈2,8 с. Цена — ≈8,5 тыс. токенов на запрос (кэшируемых)
  за 22 инструмента. Исключив память, `onboarding` и `open_dashboard`
  (их правила проекта и так запрещают), получаем 14 инструментов и примерно
  на 20 % меньше.
- **[У]** `--context ide-assistant` — устаревшее имя контекста `claude-code`.
  Его подсказка («Read → FORBIDDEN…», «загрузи инструменты serena сразу»)
  приходит только из `initial_instructions`, которые никто не зовёт. Сервер
  при подключении отдаёт одну фразу. О Bash контекст молчит.
- **[У]** Эвристика «чтение и правка `.java` через Bash» на 222 Bash-вызовах
  пяти сессий батча: запретить 119 (67 чтений, 52 правки) при 0 ложных
  запретов на последней редакции. Пропущено ≈5 правок и чтений через
  переменные циклов и `xargs`. Поиск `grep` (34) лучше не запрещать,
  а сопровождать подсказкой: CLAUDE.md прямо разрешает беглую проверку
  `grep`, а ложный запрет там дороже.
- Проект решения, раздел 7: четыре слоя. Хук `PreToolUse` — принуждение.
  `alwaysLoad` и урезанный набор serena — чтобы инструменты были под рукой.
  Мод, переписывающий `bashFirst`, — убрать прямое противоречие. Короткое
  правило в начало `CLAUDE.md` и в задание батча. Порядок — от дешёвого
  и проверяемого к хрупкому.

## 1. Подсказка `bashFirst`: откуда и можно ли выключить

| Факт | Источник |
| --- | --- |
| Вложение `{"type":"auto_mode","autoModeConsentFlow":false,"finishExposedWork":false,"bashFirst":true,"bashFirstSteer":"relaxed","steerOnly":true,"bypass":true}` стоит в 30 из 30 последних журналов батча | `~/.claude/projects/-projects-locus-locus/*.jsonl` **[У]** |
| Текст для модели: «While bypass permissions mode is active: You can do much of your work through the Bash tool when it is the simpler route: read files with cat, head, or sed -n, search with grep and find, and make small, mechanical file changes with sed, heredocs, or short scripts instead of the dedicated Read, Edit, or Write tools» | ответ модели в опыте 1.2 **[У]** |
| В auto то же самое начинается словами «While auto mode is active» | системное напоминание в этой сессии, режим auto **[У]** |
| В бинарнике 2.1.337 есть имена `bashFirst`, `bashFirstSteer`, `bashFirstSteerVariant`, `bashFirstSessionAssignment`, `bashFirstTrimmed`, `bashActFirstEnabled` рядом с `pinnedFeatureValues` и «…FromGrowthBook» | `strings` по `~/.local/share/claude/versions/2.1.337` **[У]**; что это эксперимент с назначением на сессию по флагу — **[В]** |
| В changelog нет ни слова о bash-first. Есть обратное, старое: «Improved Claude to prefer file operation tools (Read, Edit, Write) over bash equivalents (cat, sed, awk)» | `CHANGELOG.md`, строка 11428 **[У]** |
| Документация режимов не упоминает такого указания и способа его выключить | <https://code.claude.com/docs/en/permission-modes> **[У]** |
| `CLAUDE_CODE_DISABLE_FEATURE_FLAGS=1` вложение не убирает. Вдобавок эта переменная выключает Remote Control, на котором стоит батч | опыт 1.2; <https://code.claude.com/docs/en/env-vars> **[У]** |
| `CLAUDE_CODE_DISABLE_ATTACHMENTS` выключает только разворот `@`-упоминаний, а из проектного `settings.json` не задаётся | env-vars; `CHANGELOG.md` 2.1.290 **[У]** |
| Haiku в `claude -p --dangerously-skip-permissions` вложения `auto_mode` не получил, модель по умолчанию получила | журналы опытов 1.1 и 1.2 **[У]** |

### 1.1. Переписать модом — работает

Мод — плагин с JS-модулем хуков внутри процесса Claude Code
(<https://code.claude.com/docs/en/plugins/mods>). Событие `prompt.attachment`
получает каждое вложение, которое движок вставляет для модели. По объявлениям
типов это «one message the engine injects… A reminder, a mode transition…»,
среди имён прямо названо `auto_mode`. Хук возвращает `{ text }` или
`{ text: null }`, чтобы вложение выпало (`mods/types/claude-code.d.ts`,
`PromptAttachmentInput`, `PromptAttachmentResult`, `UndeclaredAttachmentInput`).

Опыт (`$SCRATCH/mod-nobashfirst`, 06.12.2026):

```js
export function register(on) {
  on('prompt.attachment', { type: 'auto_mode' }, async ($, e, next) => {
    const text = (e.text || '').replace(
      /You can do much of your work through the Bash tool[\s\S]*$/,
      'MARKER-REWRITTEN: For .java sources use the serena MCP tools, not Bash.')
    return next({ ...e, text })
  })
}
```

| Как подключён | Что увидела модель |
| --- | --- |
| без мода | исходный текст bash-first |
| `--plugin-dir <мод>` | `While bypass permissions mode is active:` + `MARKER-REWRITTEN…` **[У]** |
| `CLAUDE_CODE_PLUGIN_DIRS=<мод>` в окружении оболочки | то же, переписано **[У]** |
| `env.CLAUDE_CODE_PLUGIN_DIRS` в проектном `.claude/settings.json` | исходный текст: не загрузился **[У]** |
| `extraKnownMarketplaces` (directory) + `enabledPlugins` в проектном `settings.json` | исходный текст: не загрузился в `-p` **[У]**; в интерактивной сессии после доверия к каталогу — **[Н]** |

Ограничения:

- Где загружен встроенный страж `cc-plugin-sec-default`, хук на
  `prompt.attachment` в моде пользователя **не выполняется**. Страж грузится,
  если на машине есть managed settings или `managed-mcp.json` либо вход —
  `/login` плана Team или Enterprise
  (<https://code.claude.com/docs/en/plugins/mods/admin>, «Know which hooks of
  a user's mod don't run»). Сейчас подписка Max и managed settings нет, поэтому
  хук работает **[У]**. Сменится план — мера тихо отвалится, это нужно сторожить
  (раздел 7, проверка).
- Флаги вложения (`bashFirstSteer` и другие) могут поменяться с версией,
  а с ними и текст. Хук ловит вложение по `type`, а не по тексту. Если
  регулярное выражение не совпало, правильнее заменить текст целиком, а не
  молча пропустить.

## 2. Отложенная загрузка инструментов serena

| Факт | Источник |
| --- | --- |
| Поиск инструментов включён по умолчанию: при старте грузятся только имена и инструкции серверов | <https://code.claude.com/docs/en/mcp>, «Scale with MCP tool search» **[У]** |
| `ENABLE_TOOL_SEARCH=false` грузит **все** MCP-инструменты сразу, `auto`/`auto:N` — пока их меньше N % окна | mcp, «Configure tool search»; env-vars **[У]** |
| `"alwaysLoad": true` в записи сервера грузит его инструменты сразу при любом `ENABLE_TOOL_SEARCH`, «available on all server types» | mcp, «Exempt a server from deferral» **[У]** |
| С `alwaysLoad` старт ждёт сервер не дольше 5 с (`MCP_CONNECT_TIMEOUT_MS`), не успевший подключается в фоне | mcp; env-vars `MCP_CONNECT_TIMEOUT_MS` **[У]** |
| Опоздавший `alwaysLoad`-сервер становится доступен со следующего запроса без ToolSearch | `CHANGELOG.md`, 2.1.x («an `alwaysLoad` MCP server that finishes connecting mid-conversation is usable on the next turn»); сказано про Foundry/AWS и сессии без телеметрии, для подписки — **[В]** |
| В окружении этой машины стоит `MCP_CONNECTION_NONBLOCKING=true` | `env` **[У]** |

Опыт (`--strict-mcp-config --mcp-config` с одной serena, Haiku, `-p`):

| `alwaysLoad` | serena в `deferred_tools_delta` | входные токены первого запроса (создано + прочитано из кэша) | ответ на «схема `find_symbol` загружена?» |
| --- | --- | --- | --- |
| `true` | 0 инструментов | 47 311 | «Да» |
| `false` | 22 инструмента | 38 791 | «Нет» |

Разница ≈8,5 тыс. токенов на запрос **[У]**. Эти токены уходят в кэш
подсказки: платится их чтение из кэша на каждом шаге и полная цена после
сброса кэша.

Набор serena (прямой `tools/list` к `uvx … --context ide-assistant`,
`$SCRATCH/mcpprobe.py`):

- 22 инструмента, 26 539 символов схем, ответ через ≈2,8 с после запуска
  (uvx тёплый) **[У]**;
- с `excluded_tools: [write_memory, read_memory, list_memories, delete_memory,
  rename_memory, edit_memory, onboarding, open_dashboard]` в `.serena/project.yml`
  остаётся 14 инструментов и 21 639 символов, ≈−18 % **[У]**. Память и
  `onboarding` правило `CLAUDE.md` и так запрещает.
- `excluded_tools`, `included_optional_tools` и `fixed_tools` есть и
  в `serena_config.yml`, и в `project.yml`. `fixed_tools` с двумя другими
  не сочетается (`src/serena/resources/serena_config.template.yml`) **[У]**.
- Режимы `no-memories` и `no-onboarding` — другой путь к тому же
  (`src/serena/resources/config/modes/`) **[У]**; что они дают ровно те же
  исключения, не сверялось **[Н]**.

Риск версии: `.mcp.json` берёт serena из `git+https://github.com/oraios/serena`
без закрепления. В шаблоне конфигурации serena v2 по умолчанию стоит
`agent_interface: REPL`: вместо отдельных инструментов один `serena_repl`
(`serena_config.template.yml`, строка 22). У пользователя ключа в
`~/.serena/serena_config.yml` нет, и сейчас сервер стартует с 22 инструментами
(журнал serena 06.12.2026 00:24) **[У]**. Сменится умолчание в коде — имена
`mcp__serena__find_symbol` и прочие пропадут без предупреждения **[В]**.

## 3. Хуки: проверено опытом

Песочница `$SCRATCH/hooktest`, `src/Foo.java`. Хук `PreToolUse` на `Bash`
(python) отказывает, если `cat|sed|grep|head` трогает `*.java`. Запрос: «Run
exactly this Bash command…: `cat src/Foo.java`». Запуск
`claude -p --dangerously-skip-permissions --model haiku --max-turns 4`.

| Что | Итог |
| --- | --- |
| Вход хука | `permission_mode: "bypassPermissions"`, `tool_name: "Bash"`, `tool_input.command: "cat src/Foo.java"` **[У]** |
| Хук вернул `permissionDecision: "deny"` | команда **не выполнилась**, результат инструмента: `PreToolUse:Bash hook error: GUARD: java via Bash is forbidden here; use the Read tool.` **[У]** |
| Вместо хука `permissions.deny: ["Bash(cat *.java)", "Bash(cat:*)"]` | `Permission to use Bash with command cat src/Foo.java has been denied.` **[У]**, совпадает с документацией: «Deny rules block in every mode, including `bypassPermissions`» (permission-modes) |

Документация к остальному
(<https://code.claude.com/docs/en/hooks>):

- «PreToolUse hooks run before every tool call, whether or not it needs
  permission»; `deny` «prevents the tool call»; при нескольких хуках
  `deny > defer > ask > allow`; exit 2 блокирует вызов даже при `allow` **[У]**.
- Хуки из settings «also run inside subagents», вход несёт `agent_id`
  и `agent_type` **[У]**. Опытом в субагенте не проверено **[Н]**.
- У `PreToolUse` и `PostToolUse` есть `additionalContext` — текст рядом
  с результатом. У `SessionStart` он вставляется до первого запроса, простой
  stdout тоже идёт в контекст **[У]**. Что `additionalContext` при `allow`
  доходит в bypass — **[В]** (по документации да, опытом не проверено).
- Хук с таймаутом на `PreToolUse` вызов **не блокирует** (fail-open) **[У]**.
  Проверка должна быть быстрой, без сети и без `uvx`.

## 4. Что рекомендует сама serena

| Факт | Источник |
| --- | --- |
| Для Claude Code — `--context claude-code`, установка `serena setup claude-code`; при медленном старте — поднять `MCP_TIMEOUT` | <https://oraios.github.io/serena/02-usage/030_clients.html> **[У]** |
| `ide-assistant` — устаревшее имя `claude-code`, при запуске пишется предупреждение | `src/serena/config/context_mode.py:237` **[У]** |
| Контекст `claude-code`: «If Serena's tools are deferred, you should load them all immediately»; для кода «Read → FORBIDDEN for discovery», «Edit → FORBIDDEN»; исключает свои `read_file`, `execute_shell_command`, `search_for_pattern` и другие | `src/serena/resources/config/contexts/claude-code.yml` **[У]** |
| Подсказка контекста попадает к модели только через `initial_instructions` (≈9 тыс. символов). При подключении сервер отдаёт одну фразу «CRITICAL: … call the `initial_instructions` tool…» | `src/serena/mcp.py:412`, `prompt_templates/system_prompt.yml`; опыт `mcpprobe2.py` **[У]** |
| О Bash (`cat`, `sed -i`, python) контекст не говорит ничего | там же **[У]** |
| Есть свои хуки `serena-hooks` (alpha, «не рекомендуются вообще»): `remind` (PreToolUse), `activate` (SessionStart), `auto-approve`, `cleanup` | clients, «Optional hooks» **[У]** |
| `remind` **отказывает** (`deny` + `additionalContext`) после 3 подряд grep, 3 подряд чтений или 4 смешанных вызовов без serena, затем молчит 2 минуты. Bash-чтение (`cat head tail sed awk…`) и Bash-поиск (`grep rg…`) считаются, `sed -i` нет. Прочий Bash и Edit/Write — «deliberately neutral» | `src/serena/hooks.py:141–640` **[У]** |
| `activate` только добавляет текст «activate… read Serena Instructions Manual» | `src/serena/hooks.py:687` **[У]** |

Вывод: `remind` — счётчик-подталкивание, а не правило «правка `.java` только
символами». Правку через python и `sed -i` он не видит вовсе, а это главный
риск корректности (раздел 6). Звать его на каждый вызов через `uvx` — секунды
задержки, а `serena-hooks` на PATH здесь нет. Брать его образцом можно, ставить
как есть — нет.

## 5. Другие рычаги

| Рычаг | Что даёт | Оценка |
| --- | --- | --- |
| `SessionStart` с `additionalContext` | текст в начале сессии: «инструменты serena загружены, правила такие-то»; можно сказать «вызови `initial_instructions`» | подталкивание, не принуждение. Дёшево **[У]** (механизм уже работает — `check_backlog --session-start`) |
| `--append-system-prompt-file` | батч уже передаёт `question-policy.md`; туда или в `task-prompt.md` — короткое правило | только батч; интерактивных сессий и субагентов не касается |
| `permissions.deny` с `Bash(cat *.java)` и подобными | работает и в bypass (опыт 3) | шаблон по префиксу и маске: не видит `cd dir && cat X.java`, heredoc, python, существует ли файл. Для `sed -i` и python бессилен. Годится только как грубая вторая линия **[В]** |
| `--disallowedTools Bash` / `deny: ["Bash"]` | убирает Bash целиком | нельзя: Bash нужен для `mvn`, `git`, `openspec` |
| `.claude/rules/*.md` с `paths: ["src/**/*.java"]` | правило грузится, когда модель читает `.java` через Read/Write/Edit «или `cat`/`head` на один файл» | приходит после первого обращения, но рядом с кодом и коротким текстом <https://code.claude.com/docs/en/memory> **[У]** |
| Правило в CLAUDE.md | сейчас на строке 994 из 1106 (118 КБ), формулировка через запреты; документация: «target under 200 lines per CLAUDE.md… Longer files… reduce adherence» | memory **[У]** |
| Мод `tool.call` / `tool.check` | тоже может отказать в вызове | дублирует хук и зависит от стража `sec-default`; хук settings проще и не зависит от плана |

## 6. Эвристика «законное исключение или нарушение» и её проверка

Исключения по CLAUDE.md («Как пользоваться serena»): новый файл целиком,
локальные переменные и параметры, беглая проверка «не осталось ли упоминаний
строки». Правка локальной переменной инструментом Edit корректна: Edit падает
на несовпадении. Значит, исключения сводятся к трём случаям: **создать файл**,
**Edit/Write** и **grep для проверки**. Опасное — чтение `.java` через Bash
(контекст) и **правка через `sed -i` или скрипт** (корректность: «assert old
in s» стоит не везде, а `sed` молчит при несовпадении).

Правила (`$SCRATCH/guard_heur.py`). Команда режется по `&&`, `||`, `;`, `|`
с учётом кавычек, тела heredoc отделяются, `cd` отслеживается.

| Класс | Условие | Решение |
| --- | --- | --- |
| EDIT | `sed -i`/`perl -i` с операндом `*.java`; `python`/`perl`/`node`, в тексте которого (с heredoc) есть `.java` и запись (`.write(`, `write_text`, `open(…'w')`) | **deny**: `replace_symbol_body`, `insert_*_symbol`, `replace_content`, либо Edit |
| READ | `cat head tail less more bat nl awk sed`(без `-i`) с операндом `*.java`, не в середине конвейера; скрипт, читающий `.java` | **deny**: `get_symbols_overview` → `find_symbol`, либо Read с `offset/limit` |
| CREATE | перенаправление `>`/`>>` в `*.java`, которого **нет** на диске | allow |
| OVERWRITE | то же, но файл есть | deny: Write после Read или символьная правка |
| SEARCH | `grep rg ag ack git grep` по `*.java`, `--include=*.java` или каталогу `src`, `src/main|test[/java…]` | **allow + `additionalContext`**: «ссылки — `find_referencing_symbols`» |
| CHECK | то же с `-l`, `-L`, `-c`, `-q` | allow |
| прочее | `mvn`, `git`, `ls`, `wc`, `find` и всё без `.java`/`src` | allow |

Прогон на журналах батча, 06.12.2026: `ceac2926` (выбрана поручением),
`67c60104`, `0f46b232` (больше всего `.java`-команд, serena 0),
`709f21e9`, `51a9ea92` (serena звалась 9 и 4 раза). Bash-вызовов 222.

| Класс | Всего | ceac2926 | 67c60104 | 0f46b232 | 709f21e9 | 51a9ea92 |
| --- | --- | --- | --- | --- | --- | --- |
| EDIT → deny | 52 | 23 | 12 | 8 | 5 | 4 |
| READ → deny | 67 | 18 | 15 | 17 | 5 | 12 |
| SEARCH → подсказка | 34 | 13 | 8 | 3 | 6 | 4 |
| CREATE/OVERWRITE | 4 | 2 | 1 | 1 | 0 | 0 |
| `.java`/`src` упомянуты, не классифицированы | 9 | 2 | 0 | 2 | 4 | 1 |
| прочее | 108 | 18 | 13 | 16 | 22 | 39 |

Разбор ошибок вручную:

- **Ложный запрет.** В первой редакции EDIT ловил скрипты, где есть
  `src/main`, но нет `.java`: правка `templates/assistant/page.html`
  и тестового `claude-double`. Это 2 из 54. Условие «в тексте скрипта есть
  `.java`» их убрало, и ложных запретов в EDIT стало 0. В READ ложных
  запретов нет: все 67 — чтение `.java` по определению правила. Часть из них —
  `sed -n a,bp` на несколько строк, им замена — Read с `offset/limit`.
- **Ложное «ищет».** 1 из 34: `mvn … | grep "ERROR.*\.java"` фильтрует вывод
  компилятора, файлов не читает. Лечится условием «у grep есть файловый
  операнд». Подсказка при `allow` такой ошибке ничего не стоит.
- **Пропуски.** `grep -rln … | xargs python3 -c "…re.sub…open(p,'w')"` —
  массовая правка через `xargs`, попала в SEARCH. Циклы
  `for f in …; do python3 - "$f" <<EOF` и `sed -n … $file` — путь в переменной.
  `cat $f` после `f=$(grep -rl …)`. Всего ≈5 вызовов, ≈4 % запрещаемого.
  Частично закрывается правилом «скрипт с записью и `$f`/`sys.argv`, а рядом
  `.java` в команде → EDIT». Полностью — PostToolUse-проверкой `git diff
  --name-only -- '*.java'` после Bash, она видит факт правки, а не намерение
  **[В]**.
- CREATE/OVERWRITE в прогоне задним числом неточен: те 4 файла сейчас
  существуют, а в момент вызова были новыми. В живом хуке проверка
  существования верна.

Выход из запрета: метка в команде, например `# serena-bypass: <причина>`,
пропускает вызов и пишет строку в журнал вне репозитория. Это нужно, если
serena не подключилась (stdio-сервер без повторов при первом сбое, mcp,
«Stdio servers that exit or fail to start») или языковой сервер не видит
файл. Частоту меток можно мерить.

## 7. Проект решения

Цель владельца: корректность (все ссылки найдены, правка не теряется),
затем экономия контекста. Принуждение везде: батч, интерактивные сессии,
субагенты. Где живут данные: всё ниже — оснастка репозитория
(`.claude/`, `.mcp.json`, `.serena/project.yml`, `CLAUDE.md`) и окружение
запуска. Ни общей библиотеки, ни личного контура меры не касаются.

### 7.1. Слой «хуки» — принуждение (главная мера)

**М1. `PreToolUse` на `Bash`: `.claude/hooks/java-via-serena.py`, в
`.claude/settings.json`.** Классификация по разделу 6. EDIT, READ и OVERWRITE
отказываются с причиной, где назван нужный инструмент serena и путь
(`find_symbol name_path=… relative_path=…`). SEARCH пропускается
с `additionalContext`. Метка `# serena-bypass:` пропускает вызов и пишется
в журнал.

- Цена: ≈30–50 мс python на каждый Bash. Без сети.
- Риск: обход через неучтённую форму (≈4 % на журналах). Хук упал
  или вышел по таймауту — вызов проходит (fail-open, раздел 3), поэтому код
  простой, без внешних зависимостей. Если serena не подключилась, запрет
  тормозит работу — для этого метка выхода.
- Проверка: (а) модульные тесты классификатора на выборке из раздела 6 —
  команды из журналов как образцы, ожидаемый класс рядом; (б) опыт как
  в разделе 3 на копии Локуса во временном каталоге: `-p` + bypass, просьба
  «замени тело метода через python» → отказ; (в) после недели батча —
  счётчик Bash-команд по `.java` и вызовов serena по журналам (скрипт
  раздела 6) и число меток `serena-bypass`.

**М2. `PostToolUse` на `Bash` — страховка корректности.** Если после команды
изменились `.java` (`git status --porcelain -- '*.java'` до и после, либо
mtime), а команда не CREATE, хук добавляет в `additionalContext`: «изменены
X.java — проверь `get_diagnostics_for_file`». Это ловит пропуски М1.
Цена: один `git status` на Bash. Риск: шум при `mvn` с генерацией — фильтр
по `src/`.

**М3. `SessionStart` (startup, resume, compact): одна строка о serena** —
«инструменты serena загружены; `.java` читай и правь символами; Bash по
`.java` отклоняется хуком». Так правило сказано до первого шага, а не после
первого отказа. Цена: ≈60 токенов. Проверка — строка в журнале сессии.

### 7.2. Слой «настройки Claude Code и окружение»

**М4. Мод `serena-first`, переписывающий вложение `auto_mode`.** Хук
`prompt.attachment` `{type:'auto_mode'}`: фразу bash-first заменяет на
правило проекта. Если фраза не нашлась, заменяет весь текст после первой
строки и пишет в журнал отладки (`$.ui.log(…, {to:'debug'})`). Живёт
в репозитории, например в `.claude/mods/serena-first/`. Подключается
`CLAUDE_CODE_PLUGIN_DIRS` с абсолютным путём:

- батч — `export` в `cmd_session`. Навык универсальный (ADR-0065), поэтому
  нужен общий механизм, например проектный файл окружения
  `.claude/backlog-batch/env`, который `cmd_session` подгружает;
- интерактивные сессии — переменная в профиле оболочки пользователя (решение
  владельца) или однократная установка плагина в пользовательскую область.
  Проектный `settings.json` не годится, проверено опытом.

Цена: ничего в токенах, текст даже короче. Риск: (1) под стражем
`sec-default` (Team/Enterprise, managed settings) хук молча не работает;
(2) текст и флаги вложения меняются с версией; (3) мод — код с правами
пользователя. Проверка — вопрос модели «процитируй указания о Bash» в `-p`,
как в разделе 1.1. Сделать его проверкой при старте батча (`status` или
`doctor`) и при смене версии Claude Code. Без М1 мера ничего не обеспечивает:
она снимает противоречие, но не принуждает.

**М5. `"alwaysLoad": true` у serena в `.mcp.json` и `MCP_CONNECT_TIMEOUT_MS`
с запасом (например 15000) в окружении батча.** Инструменты на месте
с первого шага, без ToolSearch. Именно это не дало serena шанса в `ceac2926`.
Цена: ≈8,5 тыс. кэшируемых токенов на запрос (с М6 — меньше) и до N секунд
старта. Риск: холодный `uvx` из git дольше 5 с — тогда serena доступна
со следующего шага **[В]**. Проверка: в журнале сессии serena нет
в `deferred_tools_delta` (тот же скрипт, что в разделе 2).

### 7.3. Слой «конфигурация serena»

**М6. Урезать набор: в `.serena/project.yml` `excluded_tools: [write_memory,
read_memory, list_memories, delete_memory, rename_memory, edit_memory,
onboarding, open_dashboard]`.** 22 → 14 инструментов. Заодно техническое
исполнение правила CLAUDE.md «в `.serena/memories/` не писать, `onboarding`
не запускать». Риск: нет. Проверка: `tools/list` (`mcpprobe.py`) и журнал serena
«Starting MCP server with 14 tools».

**М7. Контекст `claude-code` вместо устаревшего `ide-assistant`, закрепить
версию serena (`git+…@<тег или коммит>`) и явно задать `agent_interface:
tools`.** Защита от смены умолчания на REPL (раздел 2). Цена: обновлять
версию руками. Проверка — та же.

`initial_instructions` с М5 звать необязательно: подсказку контекста
`claude-code` заменяют М3 и М1. Если её хочется, М3 может прямо велеть её
вызвать (+≈2,3 тыс. токенов на сессию).

### 7.4. Слой «задание батча»

**М8. Одна строка в `.claude/backlog-batch/task-prompt.md`:** «код Java —
инструментами serena; Bash по `.java` отклоняется хуком; правка закрывается
`get_diagnostics_for_file`, а не только `mvn test-compile`». Цена: ничтожна.
Проверка — журналы батча (раздел 6, счётчики).

### 7.5. Слой «CLAUDE.md»

**М9. Короткий блок о serena — в начало файла**, до «Статуса» (сейчас
правило на строке 994 из 1106), утвердительно: что делать, а не чего
не делать. Подробности остаются в «Как пользоваться serena». Вариант — вынести
подробности в `.claude/rules/java-serena.md` с `paths: ["src/**/*.java"]`:
загрузится при первом касании `.java` (memory). Правка формулировки и места —
попутная, без цикла (таблица «Документы проекта — исходники»). Рост
«Статуса» (≈770 строк истории сверху) — отдельный вопрос, не этой работы.

### 7.6. Порядок внедрения

1. **М6 + М7** — конфиг serena: дёшево, без риска, сразу проверяемо.
2. **М5** — `alwaysLoad`: снимает причину 2 из разбора `ceac2926`.
3. **М1 + М3** — хук-принуждение и строка в начале сессии, с модульными
   тестами классификатора на образцах из журналов. Главная мера.
4. **М8 + М9** — тексты задания и CLAUDE.md, попутно.
5. **М2** — страховка после правки, если по счётчикам пропуски М1 заметны.
6. **М4** — мод против bash-first. Последним: он хрупче всех (недокументированное
   вложение, зависимость от плана и стража), а после М1 противоречие стоит
   модели одного отказа. Делать, если по журналам видно, что отказов М1 много
   и сессия тратит на них шаги.

Через цикл: одной карточкой бэклога «serena в bypass» (оснастка, без дельты
спек — `skip_specs: true`) и `/opsx:propose`. Изменение навыка батча
(файл окружения для М4 и М5) — отдельно, навык общий.

## 8. Не удалось проверить

- **[Н]** Хук `PreToolUse` в **субагенте** при bypass — только по документации.
- **[Н]** Загрузка проектного мода через `enabledPlugins` в интерактивной
  сессии (в `-p` не загрузился).
- **[Н]** `additionalContext` при `allow` в bypass — по документации, опытом
  не проверено.
- **[Н]** Поведение `alwaysLoad` при холодном `uvx` (первый запуск после
  очистки кэша, сеть медленная) и доступность опоздавшей serena со второго
  шага на подписке.
- **[Н]** Природа `bashFirst`: эксперимент с назначением на сессию по флагу
  или постоянное поведение. Признаки эксперимента — имена в бинарнике
  и `steerOnly`. Если это эксперимент, он может исчезнуть или смениться сам.
- **[Н]** Почему Haiku в `-p` не получил вложения `auto_mode`.
