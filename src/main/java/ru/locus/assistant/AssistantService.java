package ru.locus.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.locus.user.CurrentUser;
import ru.locus.user.UserId;

/**
 * Реплики Помощника от имени вошедшего учителя (ADR-0054; спека
 * {@code assistant-tools}; design.md agent-runner, Р3, Р9, Р10).
 *
 * <p>Владелец — всегда {@link CurrentUser}, не параметр: Разговоры и Реплики —
 * личный контур, чужие неотличимы от несуществующих (ADR-0027).
 *
 * <p>Начало Реплики не ждёт процесса: строка «работаю» заводится в базе —
 * там же база отклоняет вторую идущую Реплику учителя, — и после фиксации
 * Реплика отдаётся исполнителю. Именно после: исполнитель пишет исход
 * условным обновлением строки, которой до фиксации он бы не увидел.
 */
@Service
public class AssistantService {

    /** Предел длины запроса учителя в знаках. */
    public static final int PROMPT_LIMIT = 20_000;

    /** Сколько прежних Разговоров видно на странице (design.md assistant-chat, Р10). */
    public static final int CONVERSATIONS_SHOWN = 30;

    private final AssistantRepository repository;
    private final TurnRunner runner;
    private final RunningTurns running;
    private final CurrentUser currentUser;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final ObjectProvider<TurnAttachments> attachments;
    private final ObjectProvider<AwaitingReview> reviews;
    private final AvailabilityCheck availability;

    public AssistantService(AssistantRepository repository, TurnRunner runner, RunningTurns running,
            CurrentUser currentUser, TransactionTemplate transactions, Clock clock,
            ObjectProvider<TurnAttachments> attachments, ObjectProvider<AwaitingReview> reviews,
            AvailabilityCheck availability) {
        this.repository = repository;
        this.runner = runner;
        this.running = running;
        this.currentUser = currentUser;
        this.transactions = transactions;
        this.clock = clock;
        this.attachments = attachments;
        this.reviews = reviews;
        this.availability = availability;
    }

    /**
     * Очередь вычитки сделанного Помощником у вошедшего — ссылка на странице
     * разговора (problem-intake, design.md, Р6); пусто — ответчика нет или
     * вошедшему очередь не положена.
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public Optional<AwaitingReview.Queue> awaitingReview() {
        AwaitingReview review = reviews.getIfUnique();
        return review == null ? Optional.empty() : review.awaiting();
    }

    /** Доступен ли Помощник; недоступный проверяется заново ({@link AvailabilityCheck}). */
    public AssistantAvailability availability() {
        return availability.current();
    }

    /** Прежний итог проверки — для ответа на действие, которое только что проверило. */
    public AssistantAvailability lastAvailability() {
        return availability.last();
    }

    /**
     * Начать Реплику вошедшего учителя без файлов и сразу вернуться.
     *
     * @see #startTurn(Optional, String, List)
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public AssistantTurn startTurn(Optional<AssistantConversationId> conversation, String prompt) {
        return startTurn(conversation, prompt, List.of());
    }

    /**
     * Начать Реплику вошедшего учителя и сразу вернуться.
     *
     * <p>Приложенные файлы принимает ответчик {@link TurnAttachments}
     * (design.md assistant-chat, Р5) — все или ни одного, и запрос
     * Помощнику — текст учителя и через пустую строку строки ответчика
     * по одной на файл, в порядке списка (design.md assistant-multiple-files,
     * Р3); запрос может состоять из одних файлов. Отказы, не требующие
     * файла, — недоступность, пустота, идущая Реплика — проверяются
     * до приёма: отклонённая Реплика не оставляет черновика.
     *
     * <p>Разговор находится или заводится отдельной транзакцией до приёма
     * файлов: файлы ложатся в него (design.md conversation-owns-drafts, Р3).
     * Новый Разговор, чья первая Реплика отклонена, остаётся пустым —
     * в списке его нет, через срок его уберёт уборка Разговоров. Гонка двух
     * отправок может оставить файлы Разговора — они уйдут вместе с ним.
     *
     * @param conversation Разговор, который Реплика продолжает; пусто — новый Разговор
     * @param files        файлы к запросу в порядке полей; пусто — без файлов
     * @return Реплика в состоянии «работаю»
     * @throws AssistantUnavailableException          Помощник недоступен
     * @throws IllegalArgumentException               запрос пуст и файлов нет, запрос длиннее
     *                                                {@link #PROMPT_LIMIT}, файл не подходит —
     *                                                тогда текст называет его поле
     * @throws AssistantConversationNotFoundException Разговора у учителя нет — в том числе чужой
     * @throws AssistantBusyException                 у учителя уже идёт Реплика
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public AssistantTurn startTurn(Optional<AssistantConversationId> conversation, String prompt,
            List<TurnAttachment> files) {
        AssistantAvailability current = availability.current();
        if (!current.available()) {
            throw new AssistantUnavailableException(current.cause());
        }
        String text = prompt == null ? "" : prompt.strip();
        if (text.isEmpty() && files.isEmpty()) {
            throw new IllegalArgumentException("Запрос Помощнику пуст");
        }
        UserId owner = currentUser.id();
        if (!files.isEmpty() && repository.findRunningTurn(owner).isPresent()) {
            throw new AssistantBusyException();
        }
        AssistantConversationId target = transactions.execute(status -> conversation
                .map(id -> repository.findConversation(owner, id)
                        .orElseThrow(() -> new AssistantConversationNotFoundException(id))
                        .id())
                .orElseGet(() -> repository.createConversation(owner, clock.instant())));
        if (!files.isEmpty()) {
            TurnAttachments receiver = attachments.getIfUnique();
            if (receiver == null) {
                throw new IllegalArgumentException("Файлы Помощнику не принимаются");
            }
            String note = String.join("\n", receiver.attach(target, files));
            text = text.isEmpty() ? note : text + "\n\n" + note;
        }
        if (text.codePointCount(0, text.length()) > PROMPT_LIMIT) {
            throw new IllegalArgumentException("Запрос Помощнику длиннее 20 000 знаков");
        }
        String request = text;
        TurnRunner.Job job = transactions.execute(status -> {
            AssistantConversation found = repository.findConversation(owner, target)
                    .orElseThrow(() -> new AssistantConversationNotFoundException(target));
            AssistantTurnId turn = repository.startTurn(owner, found.id(), request, clock.instant());
            return new TurnRunner.Job(owner, turn, found.id(), request, found.session());
        });
        runner.start(job);
        return turn(job.turn());
    }

    /** Идущая Реплика вошедшего учителя, если она есть, — в любом его Разговоре. */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public Optional<AssistantTurn> runningTurn() {
        return repository.findRunningTurn(currentUser.id());
    }

    /**
     * Разговор, который показать на странице (design.md assistant-chat, Р3).
     * Названный — он, чужой и несуществующий — отказ. Без названного:
     * {@code fresh} — пусто (кнопка «Новый разговор»); иначе Разговор
     * с идущей Репликой, иначе последний, если его последняя Реплика начата
     * сегодня по часам приложения; иначе пусто — первая реплика нового дня
     * начинает новый Разговор.
     *
     * @throws AssistantConversationNotFoundException названного Разговора у учителя нет
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public Optional<AssistantConversation> conversation(Optional<AssistantConversationId> named, boolean fresh) {
        UserId owner = currentUser.id();
        if (named.isPresent()) {
            AssistantConversationId id = named.get();
            return Optional.of(repository.findConversation(owner, id)
                    .orElseThrow(() -> new AssistantConversationNotFoundException(id)));
        }
        if (fresh) {
            return Optional.empty();
        }
        Optional<AssistantConversationId> shown = repository.findRunningTurn(owner)
                .map(AssistantTurn::conversation)
                .or(() -> repository.latestConversation(owner)
                        .filter(latest -> LocalDate.ofInstant(latest.lastTurnAt(), clock.getZone())
                                .equals(LocalDate.now(clock)))
                        .map(ConversationSummary::id));
        return shown.flatMap(id -> repository.findConversation(owner, id));
    }

    /** Прежние Разговоры вошедшего учителя, новые сверху, не больше {@link #CONVERSATIONS_SHOWN}. */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public List<ConversationSummary> conversations() {
        return repository.conversationsOf(currentUser.id(), CONVERSATIONS_SHOWN);
    }

    /** Реплики Разговора вошедшего учителя в порядке начала; у чужого — пусто. */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public List<AssistantTurn> turns(AssistantConversationId conversation) {
        return repository.turnsOf(currentUser.id(), conversation);
    }

    /**
     * Остановить идущую Реплику вошедшего учителя. Завершившаяся остаётся
     * как есть: исход пишется один раз.
     *
     * @throws AssistantTurnNotFoundException Реплики у учителя нет — в том числе чужая
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public void stop(AssistantTurnId id) {
        AssistantTurn turn = turn(id);
        if (turn.state().running()) {
            running.stop(id);
        }
    }

    /**
     * Реплика вошедшего учителя.
     *
     * @throws AssistantTurnNotFoundException Реплики у учителя нет — в том числе чужая
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public AssistantTurn turn(AssistantTurnId id) {
        return repository.findTurn(currentUser.id(), id).orElseThrow(() -> new AssistantTurnNotFoundException(id));
    }

    /**
     * Строки хода Реплики вошедшего учителя в порядке вызова.
     *
     * @throws AssistantTurnNotFoundException Реплики у учителя нет — в том числе чужая
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public List<TurnStep> steps(AssistantTurnId id) {
        turn(id);
        return repository.stepsOf(currentUser.id(), id);
    }
}
