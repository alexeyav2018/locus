package ru.locus;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Уборка Черновиков Задачи между тестами. У репозитория уборки без
 * владельца больше нет (ADR-0070): черновик уходит только с Разговором,
 * сохранением или удалением, — а тесту нужно начинать с пустого списка.
 */
@Component
public class TestDrafts {

    private final JdbcClient database;

    public TestDrafts(JdbcClient database) {
        this.database = database;
    }

    /** Все Черновики Задачи всех учителей; строки и разметка уходят каскадом. */
    public void clearProblemDrafts() {
        database.sql("delete from problem_draft").update();
    }
}
