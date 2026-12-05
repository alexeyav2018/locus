#!/usr/bin/env python3
"""Хук PreToolUse на Bash: код Java читают и правят инструментами serena.

Решение — ADR-0071, изменение serena-guard, эвристика — заметка
openspec/research/serena-in-bypass.md, раздел 6. Команда Bash относится
к одному из классов:

    EDIT       sed -i / perl -i по .java; скрипт, пишущий .java     -> отказ
    OVERWRITE  перенаправление в существующий .java                 -> отказ
    READ       cat, head, tail, sed -n, awk… по .java; скрипт,
               читающий .java                                       -> отказ
    SEARCH     grep, rg… по коду со строками совпадений             -> пропуск
                                                                       с подсказкой
    CHECK      то же с -l, -L, -c, -q                               -> пропуск
    CREATE     перенаправление в новый .java                        -> пропуск
    OTHER      всё прочее                                           -> пропуск

Метка `# serena-bypass: <причина>` пропускает команду без разбора и пишет
строку в журнал вне репозитория. Встроенные Read, Edit, Write хук не видит.

Хук «fail-open»: любая ошибка разбора — команда проходит. Поэтому только
стандартная библиотека, без сети и без внешних программ.
"""
import json
import os
import re
import shlex
import sys
from datetime import datetime
from pathlib import Path

DENIED = ("EDIT", "OVERWRITE", "READ")
ORDER = ("EDIT", "OVERWRITE", "READ", "SEARCH", "CHECK", "CREATE", "OTHER")

READERS = {"cat", "head", "tail", "less", "more", "bat", "nl", "awk", "sed", "perl"}
GREPS = {"grep", "egrep", "fgrep", "rg", "ag", "ack"}
SCRIPTS = {"python", "python3", "perl", "node", "ruby"}
PREFIXES = {"sudo", "env", "command", "time", "nice", "nohup", "exec"}
KEYWORDS = {"do", "then", "else", "elif", "!", "{", "}", "done", "fi", "if", "while", "until"}
SEPARATORS = {";", "&&", "||", "|", "&", "(", ")", "|&", ";;"}

JAVA = re.compile(r"\.java\b")
SRC_DIR = re.compile(r"^(\./)?src(/(main|test)(/java)?)?(/[\w\-]+)*/?$")
QUIET = re.compile(r"^-[a-zA-Z]*[lLcq][a-zA-Z]*$")
QUIET_LONG = {"--files-with-matches", "--files-without-match", "--count", "--quiet", "--silent"}
WRITES = re.compile(r"\.write\(|write_text\(|write_bytes\(|open\([^)]*['\"][wa]b?\+?['\"]"
                    r"|writeFileSync|File\.write|os\.replace\(|shutil\.(copy|move)")
READS = re.compile(r"open\(|read_text\(|read_bytes\(|readFileSync|File\.read|<\$?\w*>")
BYPASS = re.compile(r"#\s*serena-bypass:[ \t]*(\S[^\n]*?)\s*$", re.MULTILINE)
VAR = re.compile(r"\$\{?(\w+)\}?")


def bypass_reason(command):
    """Причина из метки `# serena-bypass: <причина>` или None."""
    match = BYPASS.search(command)
    return match.group(1) if match else None


def classify(command, cwd):
    return classify_detail(command, cwd)[0]


def classify_detail(command, cwd):
    """(класс, путь .java для подсказки или None)."""
    if not JAVA.search(command) and not re.search(r"\bsrc\b", command):
        return "OTHER", None
    head, bodies = split_heredocs(command)
    state = Walk(cwd, bodies)
    for segment, after_pipe, before_pipe in segments(head):
        state.visit(segment, after_pipe, before_pipe)
    for cls in ORDER:
        if cls in state.found:
            return cls, state.found[cls]
    return "OTHER", None


def split_heredocs(command):
    """Командный текст без тел heredoc и тела по порядку появления."""
    lines = command.split("\n")
    head, bodies, i = [], [], 0
    while i < len(lines):
        line = lines[i]
        head.append(line)
        i += 1
        for tag in re.findall(r"<<-?\s*['\"]?(\w+)['\"]?", line):
            body = []
            while i < len(lines) and lines[i].strip() != tag:
                body.append(lines[i])
                i += 1
            i += 1
            bodies.append("\n".join(body))
    return "\n".join(head), bodies


def newlines_to_separators(text):
    """Перевод строки вне кавычек — разделитель команд."""
    out, quote = [], None
    for ch in text:
        if quote:
            if ch == quote:
                quote = None
        elif ch in "'\"":
            quote = ch
        elif ch == "\n":
            ch = " ; "
        out.append(ch)
    return "".join(out)


def tokens(text):
    lexer = shlex.shlex(newlines_to_separators(text), posix=True, punctuation_chars=";&|()<>")
    lexer.whitespace_split = True
    lexer.commenters = ""
    try:
        return list(lexer)
    except ValueError:
        return text.split()


def segments(text):
    """Простые команды: (слова, после «|», перед «|»)."""
    parts, current, after = [], [], False
    for tok in tokens(text):
        if tok in SEPARATORS:
            if current:
                parts.append([current, after, tok in ("|", "|&")])
            elif parts and tok in ("|", "|&"):
                parts[-1][2] = True
            current, after = [], tok in ("|", "|&")
        else:
            current.append(tok)
    if current:
        parts.append([current, after, False])
    return parts


class Walk:
    def __init__(self, cwd, bodies):
        self.cwd = cwd or os.getcwd()
        self.bodies = list(bodies)
        self.loops = {}          # переменная цикла -> пример .java из списка или None
        self.pipe_javaish = False
        self.found = {}

    def note(self, cls, path=None):
        if cls not in self.found or (path and not self.found[cls]):
            self.found[cls] = path

    def java_operand(self, word):
        if JAVA.search(word):
            return word
        for name in VAR.findall(word):
            if self.loops.get(name):
                return self.loops[name]
        return None

    def visit(self, words, after_pipe, before_pipe):
        if not after_pipe:
            self.pipe_javaish = False
        words = list(words)
        heredocs = [w for w in words if w in ("<<", "<<-")]
        bodies = [self.bodies.pop(0) for _ in heredocs if self.bodies]

        if words and words[0] == "for" and len(words) >= 3 and words[2] == "in":
            listed = [w for w in words[3:] if JAVA.search(w)]
            self.loops[words[1]] = listed[0] if listed else None
            return

        from_xargs = False
        while words:
            head = words[0]
            if head in KEYWORDS or re.match(r"^\w+=", head):
                words.pop(0)
            elif head in PREFIXES:
                words.pop(0)
            elif head == "timeout":
                words.pop(0)
                while words and (words[0].startswith("-") or re.match(r"^\d+[smhd]?$", words[0])):
                    words.pop(0)
            elif head == "xargs":
                from_xargs = True
                words.pop(0)
                while words and words[0].startswith("-"):
                    flag = words.pop(0)
                    if flag in ("-I", "-n", "-P", "-d", "-L", "-s") and words:
                        words.pop(0)
            else:
                break
        if not words:
            return

        program = os.path.basename(words[0])
        args, skip = [], False
        for word in words[1:]:
            if skip:
                skip = False
            elif word in (">", ">>", "<", ">&", "<<", "<<-"):
                skip = True          # цель перенаправления — не операнд команды
            else:
                args.append(word)

        if program == "cd":
            if args and not args[0].startswith("$"):
                self.cwd = os.path.normpath(os.path.join(self.cwd, os.path.expanduser(args[0])))
            return

        javaish_here = any(self.java_operand(a) for a in args) or any(SRC_DIR.match(a) for a in args)

        for i, word in enumerate(words):
            if word in (">", ">>") and i + 1 < len(words):
                target = words[i + 1]
                if JAVA.search(target):
                    exists = os.path.exists(os.path.join(self.cwd, target))
                    self.note("OVERWRITE" if exists else "CREATE", target)
        if program == "tee":
            for target in (a for a in args if JAVA.search(a)):
                exists = os.path.exists(os.path.join(self.cwd, target))
                self.note("OVERWRITE" if exists else "CREATE", target)

        in_place = any(a == "--in-place" or re.match(r"^-[a-zA-Z]*i", a) for a in args)
        if program in ("sed", "perl") and in_place:
            path = next((self.java_operand(a) for a in args if self.java_operand(a)), None)
            if path:
                self.note("EDIT", path)
            self.pipe_javaish |= javaish_here
            return

        if program in SCRIPTS:
            text = " ".join(words) + "\n" + "\n".join(bodies)
            path = (JAVA.search(text) and re.search(r"[\w./\-{}*,]*\.java\b", text).group(0)) \
                or next((self.java_operand(a) for a in args if self.java_operand(a)), None) \
                or (from_xargs and self.pipe_javaish and "src")
            if path:
                if WRITES.search(text):
                    self.note("EDIT", path)
                elif READS.search(text):
                    self.note("READ", path)
            self.pipe_javaish |= javaish_here
            return

        if program in READERS and not after_pipe:
            path = next((self.java_operand(a) for a in args if self.java_operand(a)), None)
            if path:
                self.note("READ", path)
            self.pipe_javaish |= javaish_here
            return

        if program in GREPS or (program == "git" and args[:1] == ["grep"]):
            files = grep_files(args[1:] if program == "git" else args)
            javaish = any(self.java_operand(f) or SRC_DIR.match(f) for f in files) \
                or any("*.java" in a for a in args)
            if javaish:
                quiet = any(QUIET.match(a) or a in QUIET_LONG for a in args)
                path = next((self.java_operand(f) for f in files if self.java_operand(f)), None)
                self.note("CHECK" if quiet else "SEARCH", path)
                self.pipe_javaish = True
            return

        self.pipe_javaish |= javaish_here


def grep_files(args):
    """Файловые операнды grep: всё позиционное после образца."""
    positional, pattern_given, skip = [], False, False
    for a in args:
        if skip:
            skip = False
            continue
        if a in ("-e", "-f", "--regexp", "--file", "-A", "-B", "-C", "-m", "--max-count"):
            pattern_given |= a in ("-e", "-f", "--regexp", "--file")
            skip = True
        elif a.startswith("--regexp=") or a.startswith("--file="):
            pattern_given = True
        elif a.startswith("-") and a != "-":
            continue
        else:
            positional.append(a)
    return positional if pattern_given else positional[1:]


TAIL = ("Если Bash действительно нужен (serena не подключилась, языковой сервер "
        "не видит файл), добавь в команду метку `# serena-bypass: <причина>`.")


def reason(cls, path):
    where = f" `{path}`" if path else ""
    if cls == "READ":
        return (f"Хук проекта (ADR-0071): чтение .java{where} через Bash отклонено. "
                f"Обзор файла — mcp__serena__get_symbols_overview, тело символа — "
                f"mcp__serena__find_symbol с include_body; несколько строк — Read с offset/limit. "
                + TAIL)
    if cls == "EDIT":
        return (f"Хук проекта (ADR-0071): правка .java{where} через Bash отклонена — скрипт "
                f"и sed молчат при несовпадении образца. Правь символами: "
                f"mcp__serena__replace_symbol_body, insert_before_symbol / insert_after_symbol, "
                f"replace_content; либо Edit — он падает при несовпадении. После правки — "
                f"mcp__serena__get_diagnostics_for_file. " + TAIL)
    return (f"Хук проекта (ADR-0071): перезапись существующего .java{where} через Bash "
            f"отклонена. Правь символами serena или Edit; целиком — Write после Read. " + TAIL)


SEARCH_HINT = ("Поиск пропущен. Ссылки на класс или метод находи "
               "mcp__serena__find_referencing_symbols: языковой сервер находит вызовы, "
               "а не совпадения текста (ADR-0071).")


def log_bypass(payload, why, command):
    try:
        base = Path(os.environ.get("XDG_STATE_HOME") or Path.home() / ".local" / "state")
        log = base / "locus" / "serena-bypass.log"
        log.parent.mkdir(parents=True, exist_ok=True)
        line = "\t".join([
            datetime.now().astimezone().isoformat(timespec="seconds"),
            str(payload.get("session_id", "")),
            str(payload.get("cwd", "")),
            why.replace("\t", " "),
            command[:200].replace("\n", "⏎").replace("\t", " "),
        ])
        with log.open("a", encoding="utf-8") as f:
            f.write(line + "\n")
    except OSError:
        pass


def decide(payload):
    """JSON-ответ хука или None — пропустить молча."""
    if payload.get("tool_name") != "Bash":
        return None
    command = (payload.get("tool_input") or {}).get("command") or ""
    why = bypass_reason(command)
    if why:
        log_bypass(payload, why, command)
        return None
    cls, path = classify_detail(command, payload.get("cwd") or os.getcwd())
    if cls in DENIED:
        return {"hookSpecificOutput": {"hookEventName": "PreToolUse",
                                       "permissionDecision": "deny",
                                       "permissionDecisionReason": reason(cls, path)}}
    if cls == "SEARCH":
        return {"hookSpecificOutput": {"hookEventName": "PreToolUse",
                                       "additionalContext": SEARCH_HINT}}
    return None


def main():
    try:
        answer = decide(json.loads(sys.stdin.read()))
    except Exception:  # fail-open: сломанный разбор не должен останавливать работу
        return 0
    if answer:
        print(json.dumps(answer, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
