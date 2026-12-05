#!/usr/bin/env python3
"""Замер: пользуются ли сессии Claude Code serena для Java (ADR-0071).

    python3 .claude/hooks/serena_usage.py [КАТАЛОГ_ЖУРНАЛОВ] [--since ГГГГ-ММ-ДД] [--each]

КАТАЛОГ_ЖУРНАЛОВ — каталог `*.jsonl` сессий проекта, по умолчанию журналы
клона батча `~/.claude/projects/-projects-locus-locus`. Считает:

- сессии, тронувшие Java (вызов инструмента с `.java` или вызов serena);
- из них — с вызовами serena;
- отказы хука `java_via_serena` и вызовы `find_referencing_symbols`;
- Bash-команды с `.java`, прошедшие хук (обход или эвристика пропустила);
- метки `# serena-bypass` из журнала хука.

Исходная точка (05–06.12.2026, до хука): serena в 3 сессиях из ~25,
в `ceac2926` — 56 команд Bash по `.java` и 0 вызовов serena.
Успех, принятый владельцем: serena в большинстве сессий с Java, отказов
в среднем не больше одного-двух на сессию.
"""
import argparse
import json
import os
from datetime import date, datetime
from pathlib import Path

DENY_MARK = "Хук проекта (ADR-0071)"


def session_stats(path):
    seen, java, serena, refs, denies, bash_java = set(), False, 0, 0, 0, 0
    first = None
    with open(path, encoding="utf-8") as f:
        for line in f:
            try:
                record = json.loads(line)
            except ValueError:
                continue
            first = first or record.get("timestamp")
            content = (record.get("message") or {}).get("content")
            if not isinstance(content, list):
                continue
            for block in content:
                if not isinstance(block, dict):
                    continue
                if block.get("type") == "tool_use" and block.get("id") not in seen:
                    seen.add(block.get("id"))
                    name = block.get("name", "")
                    text = json.dumps(block.get("input"), ensure_ascii=False)
                    if name.startswith("mcp__serena__"):
                        serena += 1
                        java = True
                        refs += name.endswith("find_referencing_symbols")
                    elif ".java" in text:
                        java = True
                        bash_java += name == "Bash"
                elif block.get("type") == "tool_result" and block.get("tool_use_id") not in seen:
                    seen.add(block.get("tool_use_id"))
                    result = block.get("content")
                    if not isinstance(result, str):
                        result = " ".join(x.get("text", "") for x in result or [] if isinstance(x, dict))
                    if DENY_MARK in result and block.get("is_error"):
                        denies += 1
    return {"java": java, "serena": serena, "refs": refs, "denies": denies,
            "bash_java": bash_java - denies, "first": first}


def bypass_marks(since):
    base = Path(os.environ.get("XDG_STATE_HOME") or Path.home() / ".local" / "state")
    log = base / "locus" / "serena-bypass.log"
    if not log.exists():
        return []
    marks = []
    for line in log.read_text(encoding="utf-8").splitlines():
        parts = line.split("\t")
        if len(parts) >= 4 and (not since or parts[0][:10] >= since.isoformat()):
            marks.append(parts)
    return marks


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("logs", nargs="?", default=str(Path.home() / ".claude/projects/-projects-locus-locus"))
    parser.add_argument("--since", type=date.fromisoformat)
    parser.add_argument("--each", action="store_true", help="строка на каждую сессию с Java")
    args = parser.parse_args()

    rows = []
    for path in sorted(Path(args.logs).glob("*.jsonl"), key=os.path.getmtime):
        if args.since and date.fromtimestamp(os.path.getmtime(path)) < args.since:
            continue
        stats = session_stats(path)
        if stats["java"]:
            rows.append((path.stem[:8], stats))

    if args.each:
        print(f"{'сессия':8}  serena  ссылки  отказы  bash.java")
        for sid, s in rows:
            print(f"{sid:8}  {s['serena']:6}  {s['refs']:6}  {s['denies']:6}  {s['bash_java']:9}")
        print()

    total = len(rows)
    with_serena = sum(1 for _, s in rows if s["serena"])
    denies = sum(s["denies"] for _, s in rows)
    print(f"Сессий с Java: {total}")
    print(f"  из них с serena: {with_serena}" + (f" ({100 * with_serena // total} %)" if total else ""))
    print(f"Вызовов find_referencing_symbols: {sum(s['refs'] for _, s in rows)}")
    print(f"Отказов хука: {denies}" + (f", в среднем {denies / total:.1f} на сессию" if total else ""))
    print(f"Bash-команд с .java, прошедших хук: {sum(s['bash_java'] for _, s in rows)}")
    marks = bypass_marks(args.since)
    print(f"Меток serena-bypass: {len(marks)}")
    for mark in marks[-10:]:
        print(f"  {mark[0]}  {mark[3]}")


if __name__ == "__main__":
    main()
