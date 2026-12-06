package ru.locus.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import ru.locus.AssistantDouble;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestClock;
import ru.locus.problem.AssemblyDraft;
import ru.locus.problem.AssemblyDraftService;
import ru.locus.user.Role;

/**
 * Какой Разговор показать, что делать с файлом реплики и когда Разговор
 * уходит сам (спека {@code assistant-chat}; design.md assistant-chat, Р3, Р5;
 * conversation-owns-drafts, Р6, Р8) — на сервисе, тест-двойнике команды
 * и {@link TestClock}: «вчера» и «31 день назад» задаются сдвигом часов,
 * под которым начата Реплика.
 */
class AssistantConversationsTest extends IntegrationTest {

    private static final Duration PATIENCE = Duration.ofSeconds(30);

    @Autowired
    private AssistantService service;
    @Autowired
    private AssistantRepository repository;
    @Autowired
    private AssemblyDraftService drafts;
    @Autowired
    private TestAccounts accounts;
    @Autowired
    private TestClock clock;
    @Autowired
    private AgentProperties agent;
    @Autowired
    private AgentStartup startup;

    @AfterEach
    void reset() {
        clock.reset();
        LoggedIn.nobody();
    }

    /** Сценарий «Тот же день». */
    @Test
    void todaysConversationIsShownAgain() {
        LoggedIn.as(accounts.settled(Role.TEACHER));
        AssistantTurn turn = finished(service.startTurn(Optional.empty(), "ответ"));

        assertThat(service.conversation(Optional.empty(), false))
                .map(AssistantConversation::id).contains(turn.conversation());
    }

    /** Сценарий «Следующий день»: правила дня нет, показан последний Разговор. */
    @Test
    void yesterdaysConversationIsShownAndContinued() {
        LoggedIn.as(accounts.settled(Role.TEACHER));
        clock.shift(Duration.ofDays(-1));
        AssistantTurn yesterday = finished(service.startTurn(Optional.empty(), "ответ"));
        clock.reset();

        assertThat(service.conversation(Optional.empty(), false))
                .map(AssistantConversation::id).contains(yesterday.conversation());
        AssistantTurn today = finished(service.startTurn(Optional.of(yesterday.conversation()), "ответ ещё раз"));
        assertThat(today.conversation()).isEqualTo(yesterday.conversation());
    }

    /** Из нескольких Разговоров показан тот, где говорили позже всего. */
    @Test
    void latestConversationIsShown() {
        LoggedIn.as(accounts.settled(Role.TEACHER));
        clock.shift(Duration.ofDays(-3));
        AssistantTurn older = finished(service.startTurn(Optional.empty(), "ответ"));
        clock.shift(Duration.ofDays(-2));
        finished(service.startTurn(Optional.empty(), "ответ"));
        clock.shift(Duration.ofDays(-1));
        finished(service.startTurn(Optional.of(older.conversation()), "ответ ещё раз"));
        clock.reset();

        assertThat(service.conversation(Optional.empty(), false))
                .map(AssistantConversation::id).contains(older.conversation());
    }

    /** Сценарий «Старый Разговор»: уходит при открытии страницы с черновиками и файлами. */
    @Test
    void conversationSilentForMoreThanTheTermGoesAwayWhenThePageOpens() throws IOException {
        TestAccounts.Account admin = accounts.settled(Role.ADMINISTRATOR);
        LoggedIn.as(admin);
        clock.shift(Duration.ofDays(-31));
        AssistantTurn old = finished(service.startTurn(Optional.empty(), "ответ",
                List.of(new TurnAttachment("лист.png", new ByteArrayInputStream(png())))));
        clock.shift(Duration.ofDays(-1));
        AssistantTurn recent = finished(service.startTurn(Optional.empty(), "ответ"));
        clock.reset();
        assertThat(drafts.own()).hasSize(1);
        TestAccounts.Account other = accounts.settled(Role.TEACHER);
        LoggedIn.as(other);

        assertThat(service.conversation(Optional.empty(), false)).as("у другого учителя Разговоров нет").isEmpty();

        assertThat(repository.findConversation(admin.id(), old.conversation())).isEmpty();
        assertThat(repository.findTurn(admin.id(), old.id())).isEmpty();
        LoggedIn.as(admin);
        assertThat(drafts.own()).as("файл Разговора ушёл с ним").isEmpty();
        assertThat(service.conversation(Optional.empty(), false))
                .as("вчерашний на месте и показан").map(AssistantConversation::id).contains(recent.conversation());
    }

    /** Разговор без Реплик отсчитывает срок от заведения. */
    @Test
    void conversationWithoutTurnsCountsFromItsCreation() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        AssistantConversationId empty =
                repository.createConversation(teacher.id(), clock.instant().minus(Duration.ofDays(31)));
        AssistantConversationId young =
                repository.createConversation(teacher.id(), clock.instant().minus(Duration.ofDays(29)));
        LoggedIn.as(teacher);

        service.conversation(Optional.empty(), false);

        assertThat(repository.findConversation(teacher.id(), empty)).isEmpty();
        assertThat(repository.findConversation(teacher.id(), young)).isPresent();
    }

    /** Уборка по сроку при старте Локуса — тем же путём (design.md conversation-owns-drafts, Р6). */
    @Test
    void startupSweepsStaleConversations() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        AssistantConversationId stale =
                repository.createConversation(teacher.id(), clock.instant().minus(Duration.ofDays(31)));

        startup.run(new DefaultApplicationArguments());

        assertThat(repository.findConversation(teacher.id(), stale)).isEmpty();
    }

    /** Сценарий «Разговор, к которому вернулись». */
    @Test
    void conversationReturnedToStays() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        LoggedIn.as(teacher);
        clock.shift(Duration.ofDays(-40));
        AssistantTurn first = finished(service.startTurn(Optional.empty(), "ответ"));
        clock.reset();
        clock.shift(Duration.ofDays(-1));
        finished(service.startTurn(Optional.of(first.conversation()), "ответ ещё раз"));
        clock.reset();

        assertThat(service.conversation(Optional.empty(), false))
                .map(AssistantConversation::id).contains(first.conversation());
    }

    /** Идущая Реплика держит Разговор, сколько бы она ни шла. */
    @Test
    void conversationWithARunningTurnIsNotSwept() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        LoggedIn.as(teacher);
        clock.shift(Duration.ofDays(-31));
        AssistantTurn running = service.startTurn(Optional.empty(), "зависание");
        clock.reset();

        assertThat(service.sweepStale()).isZero();
        assertThat(repository.findConversation(teacher.id(), running.conversation())).isPresent();

        service.stop(running.id());
        finished(running);
    }

    @Test
    void freshPageIsEmptyEvenWithTodaysConversation() {
        LoggedIn.as(accounts.settled(Role.TEACHER));
        finished(service.startTurn(Optional.empty(), "ответ"));

        assertThat(service.conversation(Optional.empty(), true)).isEmpty();
    }

    @Test
    void conversationWithTheRunningTurnIsShownFirst() {
        LoggedIn.as(accounts.settled(Role.TEACHER));
        clock.shift(Duration.ofDays(-1));
        AssistantTurn running = service.startTurn(Optional.empty(), "зависание");
        clock.reset();

        assertThat(service.runningTurn()).map(AssistantTurn::id).contains(running.id());
        assertThat(service.conversation(Optional.empty(), false))
                .map(AssistantConversation::id).contains(running.conversation());
        service.stop(running.id());
        finished(running);
    }

    @Test
    void namedForeignConversationIsNotFound() {
        LoggedIn.as(accounts.settled(Role.TEACHER));
        AssistantTurn alices = finished(service.startTurn(Optional.empty(), "ответ"));
        LoggedIn.as(accounts.settled(Role.TEACHER));

        assertThatThrownBy(() -> service.conversation(Optional.of(alices.conversation()), false))
                .isInstanceOf(AssistantConversationNotFoundException.class);
        assertThat(service.conversations()).isEmpty();
        assertThat(service.turns(alices.conversation())).isEmpty();
    }

    /** Сценарий «Снимок листа». */
    @Test
    void attachedPhotoBecomesTheAdministratorsDraftAndIsNamedInThePrompt() throws IOException {
        TestAccounts.Account administrator = accounts.settled(Role.ADMINISTRATOR);
        LoggedIn.as(administrator);

        AssistantTurn turn = finished(service.startTurn(Optional.empty(), "ответ: что на листе?",
                List.of(new TurnAttachment("лист.png", new ByteArrayInputStream(png())))));

        AssemblyDraft draft = drafts.own().getFirst();
        assertThat(draft.originalName()).isEqualTo("лист.png");
        assertThat(turn.prompt()).as("в Реплике — только слова учителя (assistant-layout-tidy, Р1)")
                .isEqualTo("ответ: что на листе?");
        assertThat(turn.filesNote()).isEqualTo("Файл 1: загружен черновик сборки "
                + draft.id().value() + " «лист.png», страниц: 1.");
        assertThat(AssistantDouble.record(administrator.id()))
                .as("Помощник получает слова и строку о файле через пустую строку")
                .contains("prompt:\nответ: что на листе?\n\n" + turn.filesNote() + "\n");
    }

    /** Файл первой Реплики — файл нового Разговора, второй — того же (ADR-0070). */
    @Test
    void attachedFilesBelongToTheirConversation() throws IOException {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));

        AssistantTurn first = finished(service.startTurn(Optional.empty(), "ответ",
                List.of(new TurnAttachment("первый.png", new ByteArrayInputStream(png())))));
        AssistantTurn second = finished(service.startTurn(Optional.of(first.conversation()), "ответ",
                List.of(new TurnAttachment("второй.png", new ByteArrayInputStream(png())))));

        assertThat(second.conversation()).isEqualTo(first.conversation());
        assertThat(drafts.own()).hasSize(2)
                .allSatisfy(draft -> assertThat(draft.conversation()).contains(first.conversation()));
    }

    /**
     * Сценарий «Шесть файлов и следующая Реплика»: номера сквозные по Разговору
     * (conversation-files, Р1).
     */
    @Test
    void filesAreNumberedThroughTheConversation() throws IOException {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));

        List<TurnAttachment> six = new java.util.ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            six.add(new TurnAttachment("лист " + i + ".png", new ByteArrayInputStream(png())));
        }
        AssistantTurn first = finished(service.startTurn(Optional.empty(), "ответ: шесть листов", six));
        AssistantTurn second = finished(service.startTurn(Optional.of(first.conversation()), "ответ",
                List.of(new TurnAttachment("седьмой.png", new ByteArrayInputStream(png())))));

        Map<String, AssemblyDraft> byName = drafts.own().stream()
                .collect(Collectors.toMap(AssemblyDraft::originalName, Function.identity()));
        assertThat(byName).hasSize(7);
        StringBuilder expected = new StringBuilder();
        for (int i = 1; i <= 6; i++) {
            AssemblyDraft draft = byName.get("лист " + i + ".png");
            assertThat(draft.number()).contains(i);
            expected.append(i == 1 ? "" : "\n").append("Файл ").append(i).append(": загружен черновик сборки ").append(draft.id().value())
                    .append(" «лист ").append(i).append(".png», страниц: 1.");
        }
        assertThat(first.prompt()).isEqualTo("ответ: шесть листов");
        assertThat(first.filesNote()).isEqualTo(expected.toString());
        assertThat(second.filesNote()).isEqualTo("Файл 7: загружен черновик сборки "
                + byName.get("седьмой.png").id().value() + " «седьмой.png», страниц: 1.");
    }

    /** Сценарий «Новый Разговор нумерует заново». */
    @Test
    void newConversationNumbersFromOne() throws IOException {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));

        finished(service.startTurn(Optional.empty(), "ответ", List.of(
                new TurnAttachment("a.png", new ByteArrayInputStream(png())),
                new TurnAttachment("b.png", new ByteArrayInputStream(png())),
                new TurnAttachment("c.png", new ByteArrayInputStream(png())))));
        AssistantTurn fresh = finished(service.startTurn(Optional.empty(), "ответ",
                List.of(new TurnAttachment("новый.png", new ByteArrayInputStream(png())))));

        assertThat(fresh.filesNote()).contains("Файл 1: загружен черновик сборки").contains("«новый.png»");
    }

    /**
     * Сценарий «Неподходящий файл»: отклоняется весь запрос, отказ называет
     * имя файла, номера не тратятся (conversation-files, Р1, Р2).
     */
    @Test
    void oneUnsuitableFileRefusesAllAndNamesIt() throws IOException {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));
        AssistantTurn first = finished(service.startTurn(Optional.empty(), "ответ",
                List.of(new TurnAttachment("первый.png", new ByteArrayInputStream(png())))));

        assertThatThrownBy(() -> service.startTurn(Optional.of(first.conversation()), "ответ", List.of(
                new TurnAttachment("лист.png", new ByteArrayInputStream(png())),
                new TurnAttachment("заметки.txt", new ByteArrayInputStream("текст".getBytes())))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Файл «заметки.txt» не подходит");
        assertThat(drafts.own()).hasSize(1);

        AssistantTurn next = finished(service.startTurn(Optional.of(first.conversation()), "ответ",
                List.of(new TurnAttachment("второй.png", new ByteArrayInputStream(png())))));
        assertThat(next.filesNote()).contains("Файл 2: ");
    }

    /** Отклонённая первая Реплика нового Разговора не оставляет черновиков и Разговора в списке. */
    @Test
    void refusedFirstTurnLeavesNothing() throws IOException {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));

        assertThatThrownBy(() -> service.startTurn(Optional.empty(), "ответ", List.of(
                new TurnAttachment("лист.png", new ByteArrayInputStream(png())),
                new TurnAttachment("заметки.txt", new ByteArrayInputStream("текст".getBytes())))))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(drafts.own()).isEmpty();
        assertThat(service.conversations()).isEmpty();
    }

    /** Сценарий «Только файл». */
    @Test
    void fileAloneIsAPrompt() throws IOException {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));

        AssistantTurn turn = finished(service.startTurn(Optional.empty(), "  ",
                List.of(new TurnAttachment("лист.png", new ByteArrayInputStream(png())))));

        assertThat(turn.prompt()).isEmpty();
        assertThat(turn.filesNote()).startsWith("Файл 1: загружен черновик сборки ");
    }

    /** Сценарии «Пустой запрос» и «Неподходящий файл». */
    @Test
    void emptyPromptAndUnsuitableFileStartNoTurn() {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));

        assertThatThrownBy(() -> service.startTurn(Optional.empty(), " ", List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("пуст");
        assertThatThrownBy(() -> service.startTurn(Optional.empty(), "ответ", List.of(
                new TurnAttachment("заметки.txt", new ByteArrayInputStream("текст".getBytes())))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("JPEG и PNG");

        assertThat(service.conversations()).isEmpty();
        assertThat(service.runningTurn()).isEmpty();
    }

    @Test
    void fileIsNotTakenWhileAnotherTurnRuns() throws IOException {
        LoggedIn.as(accounts.settled(Role.ADMINISTRATOR));
        AssistantTurn running = service.startTurn(Optional.empty(), "зависание");

        assertThatThrownBy(() -> service.startTurn(Optional.empty(), "ответ",
                List.of(new TurnAttachment("лист.png", new ByteArrayInputStream(png())))))
                .isInstanceOf(AssistantBusyException.class);
        assertThat(drafts.own()).isEmpty();

        service.stop(running.id());
        finished(running);
    }

    /** Спека assistant-turns, «Сеанс удалённого Разговора». */
    @Test
    void deletionForgetsOnlyItsOwnSession() throws IOException {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        LoggedIn.as(teacher);
        AssistantTurn first = finished(service.startTurn(Optional.empty(), "ответ"));
        AssistantTurn second = finished(service.startTurn(Optional.empty(), "ответ"));
        String firstSession = session(teacher, first.conversation());
        String secondSession = session(teacher, second.conversation());
        assertThat(firstSession).isNotEqualTo(secondSession);
        assertThat(sessionFiles(teacher, firstSession)).as("двойник пишет сеанс в каталог настроек").isNotEmpty();

        service.deleteConversation(first.conversation());

        assertThat(repository.findConversation(teacher.id(), first.conversation())).isEmpty();
        assertThat(service.turns(first.conversation())).isEmpty();
        assertThat(sessionFiles(teacher, firstSession)).isEmpty();
        assertThat(sessionFiles(teacher, secondSession)).isNotEmpty();
        AssistantTurn resumed = finished(service.startTurn(Optional.of(second.conversation()), "ответ"));
        assertThat(resumed.state()).isEqualTo(TurnState.DONE);
        assertThat(session(teacher, second.conversation())).isEqualTo(secondSession);
    }

    /** Спека assistant-chat, «Идёт Реплика». */
    @Test
    void conversationWithARunningTurnIsNotDeleted() {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        LoggedIn.as(teacher);
        AssistantTurn running = service.startTurn(Optional.empty(), "зависание");

        assertThatThrownBy(() -> service.deleteConversation(running.conversation()))
                .isInstanceOf(ConversationBusyException.class)
                .hasMessageContaining("дождитесь");
        assertThat(repository.findConversation(teacher.id(), running.conversation())).isPresent();

        service.stop(running.id());
        finished(running);
        service.deleteConversation(running.conversation());
        assertThat(repository.findConversation(teacher.id(), running.conversation())).isEmpty();
    }

    private String session(TestAccounts.Account owner, AssistantConversationId conversation) {
        return repository.findConversation(owner.id(), conversation).orElseThrow().session();
    }

    private List<Path> sessionFiles(TestAccounts.Account owner, String session) throws IOException {
        Path config = agent.workspaces().toAbsolutePath().normalize()
                .resolve(Long.toString(owner.id().value())).resolve("config");
        if (!Files.isDirectory(config)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(config)) {
            return paths.filter(path -> path.getFileName().toString().startsWith(session)).toList();
        }
    }

    private AssistantTurn finished(AssistantTurn turn) {
        Instant deadline = Instant.now().plus(PATIENCE);
        while (Instant.now().isBefore(deadline)) {
            AssistantTurn current = repository.findTurn(turn.owner(), turn.id()).orElseThrow();
            if (!current.state().running()) {
                return current;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("Реплика " + turn.id().value() + " не завершилась за " + PATIENCE);
    }

    private static byte[] png() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
