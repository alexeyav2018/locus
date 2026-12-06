package ru.locus.assistant;

import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.locus.user.CurrentUser;
import ru.locus.user.Role;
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

    /**
     * Пометка в конце запроса Помощнику, пока у Разговора нет названия: по ней
     * навык рабочего места велит назвать Разговор в этой Реплике (design.md
     * conversation-title-after-interrupt, Р1, Р4).
     */
    static final String UNTITLED_NOTE = "\n\n[Локус: у Разговора нет названия — дай его в этой реплике.]";

    /** Сколько прежних Разговоров видно на странице (design.md assistant-chat, Р10). */
    public static final int CONVERSATIONS_SHOWN = 30;

    /** Предел длины названия Разговора в знаках (design.md assistant-three-panes, Р3). */
    public static final int TITLE_LIMIT = 80;

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private final AssistantRepository repository;
    private final TurnRunner runner;
    private final RunningTurns running;
    private final CurrentUser currentUser;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final ObjectProvider<TurnAttachments> attachments;
    private final ObjectProvider<AwaitingReview> reviews;
    private final AvailabilityCheck availability;
    private final ObjectProvider<ConversationContent> contents;
    private final ObjectProvider<ConversationFiles> files;
    private final AgentWorkspaces workspaces;
    private final AgentProperties properties;
    private final CurrentConversation currentConversation;

    public AssistantService(AssistantRepository repository, TurnRunner runner, RunningTurns running,
            CurrentUser currentUser, TransactionTemplate transactions, Clock clock,
            ObjectProvider<TurnAttachments> attachments, ObjectProvider<AwaitingReview> reviews,
            AvailabilityCheck availability, ObjectProvider<ConversationContent> contents,
            ObjectProvider<ConversationFiles> files, AgentWorkspaces workspaces, AgentProperties properties, CurrentConversation currentConversation) {
        this.currentConversation = currentConversation;
        this.repository = repository;
        this.runner = runner;
        this.running = running;
        this.currentUser = currentUser;
        this.transactions = transactions;
        this.clock = clock;
        this.attachments = attachments;
        this.reviews = reviews;
        this.availability = availability;
        this.contents = contents;
        this.files = files;
        this.workspaces = workspaces;
        this.properties = properties;
    }

    /**
     * Очередь вычитки сделанного Помощником в Разговоре вошедшего — ссылка
     * на странице разговора (problem-intake, design.md, Р6;
     * assistant-three-panes, Р6); пусто — ответчика нет или вошедшему очередь
     * не положена.
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public Optional<AwaitingReview.Queue> awaitingReview(AssistantConversationId conversation) {
        AwaitingReview review = reviews.getIfUnique();
        return review == null ? Optional.empty() : review.awaiting(conversation);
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
     * по одной на файл, в порядке списка и номеров в Разговоре (design.md
     * assistant-multiple-files, Р3; conversation-files, Р2); запрос может состоять из одних файлов.
     * Реплика хранит слова учителя и строки о файлах порознь: диалог показывает
     * только слова (design.md assistant-layout-tidy, Р1).
     * Пока у Разговора нет названия, Помощнику запрос уходит с пометкой
     * {@link #UNTITLED_NOTE} в конце; хранится он без неё. Отказы, не требующие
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
     * @param files        файлы к запросу в порядке, в каком их прислала страница; номера
     *                     в Разговоре им выдаёт ответчик (design.md conversation-files, Р1);
     *                     пусто — без файлов
     * @return Реплика в состоянии «работаю»
     * @throws AssistantUnavailableException          Помощник недоступен
     * @throws IllegalArgumentException               запрос пуст и файлов нет, запрос длиннее
     *                                                {@link #PROMPT_LIMIT}, файл не подходит —
     *                                                тогда текст называет его имя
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
        String filesNote = null;
        if (!files.isEmpty()) {
            TurnAttachments receiver = attachments.getIfUnique();
            if (receiver == null) {
                throw new IllegalArgumentException("Файлы Помощнику не принимаются");
            }
            filesNote = String.join("\n", receiver.attach(target, files));
        }
        // Помощнику — слова и строки о файлах через пустую строку; в Реплике — порознь
        // (design.md assistant-layout-tidy, Р1, Р4).
        String request = filesNote == null ? text : text.isEmpty() ? filesNote : text + "\n\n" + filesNote;
        if (request.codePointCount(0, request.length()) > PROMPT_LIMIT) {
            throw new IllegalArgumentException("Запрос Помощнику длиннее 20 000 знаков");
        }
        String words = text;
        String note = filesNote;
        TurnRunner.Job job = transactions.execute(status -> {
            AssistantConversation found = repository.findConversation(owner, target)
                    .orElseThrow(() -> new AssistantConversationNotFoundException(target));
            AssistantTurnId turn;
            try {
                turn = repository.startTurn(owner, found.id(), words, note, clock.instant());
            } catch (DataIntegrityViolationException deleted) {
                // Разговор удалён, пока Реплика ждала его ключа (design.md conversation-owns-drafts, Р4).
                throw new AssistantConversationNotFoundException(target);
            }
            // Пометка — только Помощнику, не в хранимую Реплику (design.md conversation-title-after-interrupt, Р2, Р3).
            String toAssistant = repository.conversationTitle(owner, found.id()).isPresent()
                    ? request
                    : request + UNTITLED_NOTE;
            return new TurnRunner.Job(owner, turn, found.id(), toAssistant, found.session());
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
     * Разговор, который показать на странице (design.md assistant-chat, Р3;
     * conversation-owns-drafts, Р8). Сначала попутная уборка Разговоров
     * по сроку ({@link #sweepStale()}, Р6). Названный — он, чужой
     * и несуществующий — отказ. Без названного: {@code fresh} — пусто
     * (кнопка «Новый разговор»); иначе Разговор с идущей Репликой, иначе
     * последний с Репликами, сколько бы времени ни прошло; без них — пусто.
     *
     * @throws AssistantConversationNotFoundException названного Разговора у учителя нет
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public Optional<AssistantConversation> conversation(Optional<AssistantConversationId> named, boolean fresh) {
        sweepStale();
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
                .or(() -> repository.latestConversation(owner).map(ConversationSummary::id));
        return shown.flatMap(id -> repository.findConversation(owner, id));
    }

    /**
     * Разговоры вошедшего учителя, новые сверху, не больше
     * {@link #CONVERSATIONS_SHOWN}, с числом черновиков каждого — одним
     * вопросом к областям на весь список (design.md assistant-three-panes, Р5).
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public List<ListedConversation> conversations() {
        UserId owner = currentUser.id();
        List<ConversationSummary> summaries = repository.conversationsOf(owner, CONVERSATIONS_SHOWN);
        List<AssistantConversationId> ids = summaries.stream().map(ConversationSummary::id).toList();
        List<Map<AssistantConversationId, ConversationContent.Held>> answers = contents.orderedStream()
                .map(content -> content.held(owner, ids))
                .toList();
        return summaries.stream()
                .map(summary -> new ListedConversation(summary, answers.stream()
                        .map(answer -> answer.getOrDefault(summary.id(), ConversationContent.Held.NONE))
                        .reduce(ConversationContent.Held.NONE, ConversationContent.Held::plus)
                        .drafts()))
                .toList();
    }

    /**
     * Файлы показанного Разговора вошедшего — панель файлов (design.md
     * assistant-three-panes, Р7). Пусто — панели нет: файлы прикладывает
     * к Реплике только Администратор, у Учителя их нет. Без показанного
     * Разговора у Администратора панель есть, файлов в ней нет. Чужой
     * Разговор — пустой список.
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public Optional<List<ConversationFile>> files(Optional<AssistantConversationId> conversation) {
        if (currentUser.loggedIn().filter(user -> user.hasRole(Role.ADMINISTRATOR)).isEmpty()) {
            return Optional.empty();
        }
        ConversationFiles answering = files.getIfUnique();
        if (answering == null || conversation.isEmpty()) {
            return Optional.of(List.of());
        }
        return Optional.of(answering.files(currentUser.id(), conversation.get()));
    }

    /**
     * Сводки названных Разговоров вошедшего учителя — для списка вычитки,
     * называющего Разговор каждого черновика (design.md
     * conversation-owns-drafts, Р9). Чужих и Разговоров без Реплик в ответе нет.
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public Map<AssistantConversationId, ConversationSummary> summaries(Collection<AssistantConversationId> ids) {
        return repository.summariesOf(currentUser.id(), Set.copyOf(ids)).stream()
                .collect(Collectors.toMap(ConversationSummary::id, summary -> summary));
    }

    /**
     * Даёт название Разговору, в котором идёт Реплика (design.md
     * assistant-three-panes, Р3). Разговор — из личности вызова
     * ({@link CurrentConversation}), а не из аргумента: Помощник называет
     * только свой. Название пишется один раз; учитель его не правит.
     *
     * @return записанное название — обрезанное по краям
     * @throws IllegalArgumentException вызов не из Реплики, название пустое,
     *                                  длиннее {@link #TITLE_LIMIT} знаков
     *                                  или у Разговора уже есть название
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public String nameConversation(String title) {
        AssistantConversationId conversation = currentConversation.id()
                .orElseThrow(() -> new IllegalArgumentException("Название разговору даёт Помощник в реплике"));
        String name = title == null ? "" : title.strip().replaceAll("\\s+", " ");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Название разговора пусто");
        }
        if (name.codePointCount(0, name.length()) > TITLE_LIMIT) {
            throw new IllegalArgumentException("Название разговора длиннее " + TITLE_LIMIT + " знаков");
        }
        UserId owner = currentUser.id();
        if (!repository.nameConversation(owner, conversation, name)) {
            String current = repository.conversationTitle(owner, conversation)
                    .orElseThrow(() -> new AssistantConversationNotFoundException(conversation));
            throw new IllegalArgumentException("У разговора уже есть название «" + current + "»; оно не меняется");
        }
        return name;
    }

    /** Реплики Разговора вошедшего учителя в порядке начала; у чужого — пусто. */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public List<AssistantTurn> turns(AssistantConversationId conversation) {
        return repository.turnsOf(currentUser.id(), conversation);
    }

    /**
     * Что пропадёт с Разговором вошедшего учителя — для подтверждения
     * удаления: сумма ответов всех областей {@link ConversationContent}.
     *
     * @throws AssistantConversationNotFoundException Разговора у учителя нет — в том числе чужой
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public ConversationContent.Held held(AssistantConversationId id) {
        UserId owner = currentUser.id();
        repository.findConversation(owner, id).orElseThrow(() -> new AssistantConversationNotFoundException(id));
        return contents.orderedStream()
                .map(content -> content.held(owner, id))
                .reduce(ConversationContent.Held.NONE, ConversationContent.Held::plus);
    }

    /**
     * Удалить Разговор вошедшего учителя (ADR-0070; design.md
     * conversation-owns-drafts, Р4): одной транзакцией — данные всех
     * областей {@link ConversationContent}, затем Разговор с Репликами
     * и ходом; после фиксации — его сеанс Claude Code в каталоге настроек
     * учителя (Р5). Задачи, заведённые в Разговоре, остаются.
     *
     * <p>Строка Разговора берётся на запись: Реплика, начатая в нём
     * одновременно, ждёт и после удаления получает отказ базы.
     *
     * @throws AssistantConversationNotFoundException Разговора у учителя нет — в том числе чужой
     * @throws ConversationBusyException              в Разговоре идёт Реплика
     */
    @PreAuthorize("hasAnyRole('TEACHER', 'ADMINISTRATOR')")
    public void deleteConversation(AssistantConversationId id) {
        remove(currentUser.id(), id);
    }

    /**
     * Уборка Разговоров по сроку (ADR-0070; design.md conversation-owns-drafts,
     * Р6): Разговор любого учителя, где {@code locus.agent.conversation-ttl}
     * не начиналось Реплик (без Реплик — с заведения), удаляется тем же путём,
     * что вручную. Зовут её открытие страницы Помощника и старт Локуса —
     * без расписания (ADR-0014). Разговор, в котором Реплика началась или
     * который удалили между выборкой и удалением, пропускается.
     *
     * @return сколько Разговоров удалено
     */
    public int sweepStale() {
        int removed = 0;
        for (AssistantConversation stale :
                repository.staleConversations(clock.instant().minus(properties.conversationTtl()))) {
            try {
                remove(stale.owner(), stale.id());
                removed++;
            } catch (ConversationBusyException | AssistantConversationNotFoundException raced) {
                // Реплика началась или Разговор удалили — уборке здесь делать нечего.
            }
        }
        return removed;
    }

    /** Удаление Разговора владельца — вручную и по сроку одним путём. */
    private void remove(UserId owner, AssistantConversationId id) {
        String session = transactions.execute(status -> {
            AssistantConversation found = repository.lockConversation(owner, id)
                    .orElseThrow(() -> new AssistantConversationNotFoundException(id));
            if (repository.hasRunningTurn(owner, id)) {
                throw new ConversationBusyException();
            }
            contents.orderedStream().forEach(content -> content.remove(owner, id));
            repository.deleteConversation(owner, id);
            return found.session();
        });
        try {
            workspaces.forget(owner, session);
        } catch (UncheckedIOException e) {
            // Разговор уже удалён; оставшийся файл сеанса никем не адресуется.
            log.warn("Сеанс удалённого Разговора {} остался в каталоге настроек", id.value(), e);
        }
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
