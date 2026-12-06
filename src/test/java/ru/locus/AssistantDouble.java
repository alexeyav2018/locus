package ru.locus;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import ru.locus.user.UserId;

/**
 * Что получил двойник команды Помощника ({@code src/test/resources/assistant/claude-double}):
 * его запись последнего запуска в рабочем месте учителя — аргументы, затем «prompt:»
 * и запрос со стандартного ввода.
 */
public final class AssistantDouble {

    private AssistantDouble() {
    }

    /** Запись последнего запуска двойника у учителя. */
    public static String record(UserId teacher) throws IOException {
        return Files.readString(Path.of("target/test-agent-workspaces", Long.toString(teacher.value()),
                "claude-double.txt"));
    }
}
