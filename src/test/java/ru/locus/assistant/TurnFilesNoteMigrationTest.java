package ru.locus.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.sql.Timestamp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import ru.locus.IntegrationTest;

/**
 * Миграция 0024: прежние Реплики делятся на слова учителя и строки о файлах
 * (assistant-layout-tidy, design.md Р2). Строки старого вида заводятся прямо
 * в базе, затем прогоняется тот же SQL, что у набора изменений.
 */
class TurnFilesNoteMigrationTest extends IntegrationTest {

    @Autowired
    private JdbcClient database;

    private long owner;

    private long conversation;

    @BeforeEach
    void conversation() {
        owner = database.sql("select id from user_ where login = 'admin'").query(Long.class).single();
        conversation = database.sql("""
                        insert into assistant_conversation (user_id, created_at) values (?, ?) returning id
                        """)
                .params(owner, Timestamp.from(Instant.now()))
                .query(Long.class)
                .single();
    }

    @Test
    void numberedLinesAfterTheTeachersWordsMoveToTheNote() throws IOException {
        long turn = oldTurn("что на листе?\n\nФайл 1: загружен черновик сборки 104 «лист 1.png», страниц: 1.\n"
                + "Файл 2: загружен черновик сборки 105 «лист, 2.pdf», страниц: 29.");

        split();

        assertThat(prompt(turn)).isEqualTo("что на листе?");
        assertThat(note(turn)).isEqualTo("Файл 1: загружен черновик сборки 104 «лист 1.png», страниц: 1.\n"
                + "Файл 2: загружен черновик сборки 105 «лист, 2.pdf», страниц: 29.");
    }

    @Test
    void singleFileLineOfTheFirstVersionMovesToo() throws IOException {
        long turn = oldTurn("разбери\n\nЗагружен черновик сборки 7 «скан.jpg», страниц: 2.");

        split();

        assertThat(prompt(turn)).isEqualTo("разбери");
        assertThat(note(turn)).isEqualTo("Загружен черновик сборки 7 «скан.jpg», страниц: 2.");
    }

    @Test
    void filesOnlyLeaveAnEmptyPrompt() throws IOException {
        long turn = oldTurn("Файл 3: загружен черновик сборки 9 «a.png», страниц: 1.");

        split();

        assertThat(prompt(turn)).isEmpty();
        assertThat(note(turn)).isEqualTo("Файл 3: загружен черновик сборки 9 «a.png», страниц: 1.");
    }

    @Test
    void promptWithoutFilesStaysAsItIs() throws IOException {
        String words = "найди задачи на теорему Виета\nФайл 1: загружен черновик сборки 1 «x», страниц: 1. и ещё";
        long turn = oldTurn(words);

        split();

        assertThat(prompt(turn)).isEqualTo(words);
        assertThat(note(turn)).isNull();
    }

    private long oldTurn(String prompt) {
        return database.sql("""
                        insert into assistant_turn (user_id, conversation_id, prompt, state, started_at)
                        values (?, ?, ?, 'DONE', ?) returning id
                        """)
                .params(owner, conversation, prompt, Timestamp.from(Instant.now()))
                .query(Long.class)
                .single();
    }

    private void split() throws IOException {
        String sql = new ClassPathResource("db/changelog/migrations/0024-turn-files-note.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        database.sql(sql).update();
    }

    private String prompt(long turn) {
        return database.sql("select prompt from assistant_turn where id = ?").param(turn).query(String.class).single();
    }

    private String note(long turn) {
        return database.sql("select files_note from assistant_turn where id = ?").param(turn)
                .query(String.class).optional().orElse(null);
    }
}
