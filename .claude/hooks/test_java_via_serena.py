"""Тесты хука java_via_serena (ADR-0071, изменение serena-guard).

Образцы — команды сессий батча бэклога (журналы ceac2926, 67c60104,
0f46b232, 709f21e9, 51a9ea92; заметка openspec/research/serena-in-bypass.md,
раздел 6), сокращённые до сути. Запуск:

    python3 -m unittest discover -s .claude/hooks
"""
import importlib.util
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
HOOK = HERE / "java_via_serena.py"

spec = importlib.util.spec_from_file_location("java_via_serena", HOOK)
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)


class ClassifyTest(unittest.TestCase):
    """Класс команды: EDIT, READ, OVERWRITE запрещаются; прочие — нет."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.cwd = self.tmp.name
        src = Path(self.cwd, "src/main/java/ru/locus/problem")
        src.mkdir(parents=True)
        for name in ("AssemblyDraft.java", "ProblemDraftService.java"):
            (src / name).write_text("class X {}\n")

    def tearDown(self):
        self.tmp.cleanup()

    def assertClass(self, expected, command):
        self.assertEqual(expected, guard.classify(command, self.cwd), command)

    # --- чтение -------------------------------------------------------------

    def test_cat_of_java_files_is_read(self):
        self.assertClass("READ", "cd src/main/java/ru/locus/problem && cat AssemblyDraft.java ProblemDraftService.java")

    def test_sed_print_range_is_read(self):
        self.assertClass("READ", "sed -n 60,160p src/test/java/ru/locus/assistant/ProblemDraftToolsTest.java")

    def test_head_and_tail_are_read(self):
        self.assertClass("READ", "head -40 src/main/java/ru/locus/problem/AssemblyDraft.java")
        self.assertClass("READ", "tail -n 20 src/main/java/ru/locus/problem/AssemblyDraft.java")

    def test_script_reading_java_without_writing_is_read(self):
        self.assertClass("READ", "python3 -c \"print(open('src/main/java/ru/locus/problem/AssemblyDraft.java').read())\"")

    def test_reader_in_loop_over_java_files_is_read(self):
        self.assertClass("READ", 'for f in src/main/java/ru/locus/problem/*.java; do sed -n 1,20p "$f"; done')

    # --- правка -------------------------------------------------------------

    def test_python_heredoc_replacing_in_java_is_edit(self):
        self.assertClass("EDIT", """cd src/main/java/ru/locus/problem && python3 - <<'EOF'
p='AssemblyDraft.java'
s=open(p).read()
old="import java.time.Instant;"
assert old in s; s=s.replace(old, "import java.time.Clock;")
open(p,'w').write(s)
EOF""")

    def test_sed_in_place_on_java_is_edit(self):
        self.assertClass("EDIT", "sed -i 's/foo/bar/' src/main/java/ru/locus/problem/AssemblyDraft.java")

    def test_perl_in_place_on_java_is_edit(self):
        self.assertClass("EDIT", "perl -pi -e 's/foo/bar/' src/main/java/ru/locus/problem/AssemblyDraft.java")

    def test_xargs_script_rewriting_files_found_in_java_tree_is_edit(self):
        self.assertClass("EDIT", """grep -rln "ConversationScope.all" src/test | xargs -r python3 -c "
import sys,re
for p in sys.argv[1:]:
    s=open(p).read()
    s=re.sub(r'x', 'y', s)
    open(p,'w').write(s)
\"""")

    def test_script_in_loop_over_java_files_is_edit(self):
        self.assertClass("EDIT", """for f in src/test/java/ru/locus/problem/*.java; do python3 - "$f" <<'EOF'
import sys
p=sys.argv[1]; s=open(p).read()
open(p,'w').write(s.replace('a','b'))
EOF
done""")

    # --- перезапись и новый файл -------------------------------------------

    def test_redirect_into_existing_java_is_overwrite(self):
        self.assertClass("OVERWRITE", "cat > src/main/java/ru/locus/problem/AssemblyDraft.java <<'EOF'\nclass A {}\nEOF")

    def test_redirect_into_new_java_is_create(self):
        self.assertClass("CREATE", "cat > src/main/java/ru/locus/Counted.java <<'EOF'\npackage ru.locus;\nEOF")

    # --- поиск и проверка --------------------------------------------------

    def test_grep_lines_in_sources_is_search(self):
        self.assertClass("SEARCH", 'grep -rn "new AssemblyDraft(\\|new ProblemDraft(" src/ | grep -v "AssemblyDraftId"')

    def test_grep_in_named_java_file_is_search(self):
        self.assertClass("SEARCH", "grep -n -B8 -A6 'returning version' src/main/java/ru/locus/problem/AssemblyDraft.java")

    def test_grep_listing_files_is_check(self):
        self.assertClass("CHECK", 'grep -rln "AssemblyDraftRepository" src/ | sort')

    def test_grep_count_is_check(self):
        self.assertClass("CHECK", 'grep -rc "TurnTokens" --include=*.java src/main')

    # --- прочее: не трогать ------------------------------------------------

    def test_compiler_output_filtered_by_grep_is_other(self):
        self.assertClass("OTHER", 'mvn -q test-compile -o 2>&1 | grep "ERROR.*\\.java" | sort -u')

    def test_listing_and_counting_is_other(self):
        self.assertClass("OTHER", "ls src/main/java/ru/locus/problem/ && wc -l src/main/java/ru/locus/problem/*.java")

    def test_script_editing_template_under_src_is_other(self):
        self.assertClass("OTHER", """python3 - <<'EOF'
p='src/main/resources/templates/assistant/page.html'
s=open(p).read(); open(p,'w').write(s.replace('a','b'))
EOF""")

    def test_reading_documents_is_other(self):
        self.assertClass("OTHER", "cat openspec/changes/x/tasks.md && sed -n 100,125p src/main/resources/application.yaml")

    def test_git_and_maven_are_other(self):
        self.assertClass("OTHER", "git diff -- src/main/java/ru/locus/problem/AssemblyDraft.java")
        self.assertClass("OTHER", "mvn test -o -Dtest=AssemblyDraftToolsTest")

    # --- составная команда -------------------------------------------------

    def test_strictest_part_wins(self):
        self.assertClass("READ", 'grep -rn "Draft" src/ ; cat src/main/java/ru/locus/problem/AssemblyDraft.java')
        self.assertClass("EDIT", "cat src/main/java/ru/locus/problem/AssemblyDraft.java && sed -i 's/a/b/' src/main/java/ru/locus/problem/AssemblyDraft.java")

    # --- известные пропуски (≈4 %, заметка исследования, раздел 6) ----------

    def test_known_miss_path_in_variable_from_grep(self):
        # Путь получен из подстановки команды — хук его не видит: чтение
        # `cat "$f"` проходит. Ловить такое — страховка PostToolUse, по замеру.
        command = 'f=$(grep -rl "class AssemblyDraft" src); cat "$f"'
        self.assertNotIn(guard.classify(command, self.cwd), guard.DENIED, command)


class BypassMarkTest(unittest.TestCase):
    def test_mark_with_reason_is_recognised(self):
        self.assertEqual("языковой сервер не видит файл",
                         guard.bypass_reason("cat A.java  # serena-bypass: языковой сервер не видит файл"))

    def test_mark_without_reason_does_not_count(self):
        self.assertIsNone(guard.bypass_reason("cat A.java  # serena-bypass:"))

    def test_no_mark(self):
        self.assertIsNone(guard.bypass_reason("cat A.java"))


class HookProtocolTest(unittest.TestCase):
    """Хук целиком: JSON на входе, решение на выходе, журнал меток."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.cwd = Path(self.tmp.name, "repo")
        java = self.cwd / "src/main/java/A.java"
        java.parent.mkdir(parents=True)
        java.write_text("class A {}\n")
        self.state = Path(self.tmp.name, "state")

    def tearDown(self):
        self.tmp.cleanup()

    def run_hook(self, command, tool="Bash"):
        payload = {"session_id": "s1", "cwd": str(self.cwd), "hook_event_name": "PreToolUse",
                   "tool_name": tool, "tool_input": {"command": command}}
        env = dict(os.environ, XDG_STATE_HOME=str(self.state))
        done = subprocess.run([sys.executable, str(HOOK)], input=json.dumps(payload),
                              capture_output=True, text=True, env=env, timeout=30)
        self.assertEqual(0, done.returncode, done.stderr)
        return json.loads(done.stdout) if done.stdout.strip() else None

    def test_read_is_denied_with_serena_tool_named(self):
        out = self.run_hook("cat src/main/java/A.java")["hookSpecificOutput"]
        self.assertEqual("deny", out["permissionDecision"])
        self.assertIn("get_symbols_overview", out["permissionDecisionReason"])
        self.assertIn("src/main/java/A.java", out["permissionDecisionReason"])
        self.assertIn("serena-bypass", out["permissionDecisionReason"])

    def test_edit_is_denied_with_symbol_edit_named(self):
        out = self.run_hook("sed -i 's/A/B/' src/main/java/A.java")["hookSpecificOutput"]
        self.assertEqual("deny", out["permissionDecision"])
        self.assertIn("replace_symbol_body", out["permissionDecisionReason"])

    def test_search_passes_with_hint(self):
        out = self.run_hook('grep -rn "class A" src/')["hookSpecificOutput"]
        self.assertNotIn("permissionDecision", out)
        self.assertIn("find_referencing_symbols", out["additionalContext"])

    def test_other_command_passes_silently(self):
        self.assertIsNone(self.run_hook("mvn -q test-compile -o"))

    def test_other_tool_passes_silently(self):
        self.assertIsNone(self.run_hook("cat src/main/java/A.java", tool="Read"))

    def test_bypass_mark_passes_and_is_logged(self):
        self.assertIsNone(self.run_hook("cat src/main/java/A.java  # serena-bypass: serena не подключилась"))
        log = (self.state / "locus" / "serena-bypass.log").read_text()
        self.assertIn("serena не подключилась", log)
        self.assertIn("s1", log)

    def test_broken_input_passes(self):
        done = subprocess.run([sys.executable, str(HOOK)], input="не json", capture_output=True,
                              text=True, timeout=30)
        self.assertEqual(0, done.returncode)
        self.assertEqual("", done.stdout.strip())


if __name__ == "__main__":
    unittest.main()
