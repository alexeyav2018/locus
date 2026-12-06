package ru.locus.assistant;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.WebUtils;
import ru.locus.Addresses;
import ru.locus.upload.LargeUpload;

/**
 * Страница разговора с Помощником (design.md assistant-chat, Р1–Р4, Р7–Р11):
 * показанный Разговор с Репликами, форма запроса, «Остановить» и прежние
 * Разговоры. Видна обеим ролям; Разговоры — свои у каждого (ADR-0027).
 *
 * <p>После отправки и остановки — переадресация на адрес Разговора с якорем
 * Реплики: самообновление {@code meta refresh} перечитывает GET, а не
 * повторяет отправку. Отказ сервиса — та же страница в ответ на POST
 * с текстом отказа и набранным запросом.
 *
 * <p>Контроллер тонкий (standards.md, «Слои и границы»): какой Разговор
 * показать, решает {@link AssistantService}; здесь — только показ: время
 * в зоне часов приложения, итог Реплики строкой и HTML ответа
 * ({@link AnswerMarkdown}) с возвратом на показанный Разговор.
 */
@Controller
public class AssistantController {

    private static final String TURNS = Addresses.ASSISTANT + "/turns";
    private static final String CONVERSATIONS = Addresses.ASSISTANT + "/conversations";

    /** Боковые панели узкого экрана — значения параметра {@code pane} (design.md assistant-three-panes, Р1). */
    static final String PANE_CONVERSATIONS = "conversations";
    static final String PANE_FILES = "files";

    /** Поле файлов формы: одно, с выбором нескольких файлов (design.md conversation-files, Р3). */
    private static final String FILES = "files";

    private final AssistantService service;
    private final Clock clock;

    public AssistantController(AssistantService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    /**
     * Реплика, как её показывает страница.
     *
     * @param startedAt время начала в зоне часов приложения
     * @param answer    HTML ответа ({@link AnswerMarkdown}) либо {@code null}, если ответа нет
     * @param total     «N токенов входа, M выхода · $…» либо {@code null}, если итога не было
     */
    public record TurnView(AssistantTurn turn, LocalTime startedAt, String answer, String total) {
    }

    /**
     * Разговор в списке: сколько в нём черновиков и когда говорили последний
     * раз — в зоне часов приложения.
     */
    public record EarlierConversation(ConversationSummary summary, int drafts, LocalDateTime lastTurnAt) {
    }

    /**
     * Страница Помощника; с {@code file} — просмотр файла показанного Разговора
     * в средней панели вместо диалога (design.md conversation-file-viewer, Р1).
     * Просмотр без названного Разговора и с не положительным номером — 404 (Р2).
     */
    @GetMapping(Addresses.ASSISTANT)
    public String page(@RequestParam(required = false) Long conversation,
                       @RequestParam(name = "new", defaultValue = "false") boolean fresh,
                       @RequestParam(required = false) String pane,
                       @RequestParam(required = false) Integer file,
                       Model model) {
        if (file != null && (conversation == null || file <= 0)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return render(named(conversation), fresh, pane(pane), file, true, model);
    }

    /**
     * Начать Реплику в показанном Разговоре, а без него — в новом. Файлы
     * поля {@code files} принимает сервис через {@link TurnAttachments}
     * в порядке, в каком их прислала страница; номер в Разговоре им выдаёт
     * приём (design.md conversation-files, Р1, Р3). Предел загрузки — инструмента
     * черновиков, а не общий: PDF сборника весит десятки мегабайт
     * ({@link LargeUpload}). Запрос сверх него сюда не доходит — его
     * отклоняет {@link TooLargeTurnRefusal}.
     */
    @LargeUpload
    @PostMapping(TURNS)
    public String start(@RequestParam(required = false) Long conversation,
                        @RequestParam(defaultValue = "") String prompt,
                        HttpServletRequest request,
                        Model model) {
        Optional<AssistantConversationId> target = named(conversation);
        try {
            AssistantTurn turn = startWithFiles(target, prompt, files(request));
            return "redirect:" + turnAddress(turn);
        } catch (IllegalArgumentException | AssistantBusyException | AssistantUnavailableException refusal) {
            model.addAttribute("error", refusal.getMessage());
            model.addAttribute("prompt", prompt);
            return render(target, true, null, null, false, model);
        }
    }

    /** Остановить свою Реплику; чужая и несуществующая — 404. */
    @PostMapping(TURNS + "/{id}/stop")
    public String stop(@PathVariable long id) {
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        AssistantTurnId turn = new AssistantTurnId(id);
        service.stop(turn);
        return "redirect:" + turnAddress(service.turn(turn));
    }

    /**
     * Удалить свой Разговор (design.md conversation-owns-drafts, Р8) и открыть
     * страницу без названного — последний из оставшихся. Чужой
     * и несуществующий — 404; идущая в нём Реплика — та же страница Разговора
     * с отказом в раскрытом блоке удаления.
     */
    @PostMapping(CONVERSATIONS + "/{id}/delete")
    public String delete(@PathVariable long id, Model model) {
        Optional<AssistantConversationId> target = named(id);
        try {
            service.deleteConversation(target.orElseThrow());
            return "redirect:" + Addresses.ASSISTANT;
        } catch (ConversationBusyException refusal) {
            model.addAttribute("deletionError", refusal.getMessage());
            return render(target, false, null, null, false, model);
        }
    }

    /**
     * Непустые файлы поля {@code files} в порядке, в каком их прислала
     * страница; без файлов — пусто. Пустую часть браузер шлёт при пустом
     * поле — она отбрасывается (design.md conversation-files, Р3).
     */
    private static List<MultipartFile> files(HttpServletRequest request) {
        MultipartHttpServletRequest parts = WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
        if (parts == null) {
            return List.of();
        }
        return parts.getFiles(FILES).stream().filter(file -> !file.isEmpty()).toList();
    }

    /** Потоки открываются все до вызова сервиса и закрываются все, что бы ни случилось. */
    private AssistantTurn startWithFiles(Optional<AssistantConversationId> target, String prompt,
                                         List<MultipartFile> files) {
        List<InputStream> opened = new ArrayList<>();
        try {
            List<TurnAttachment> attachments = new ArrayList<>();
            for (MultipartFile file : files) {
                InputStream content = file.getInputStream();
                opened.add(content);
                attachments.add(new TurnAttachment(file.getOriginalFilename(), content));
            }
            return service.startTurn(target, prompt, attachments);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            closeAll(opened);
        }
    }

    private static void closeAll(List<InputStream> opened) {
        for (InputStream content : opened) {
            try {
                content.close();
            } catch (IOException ignored) {
                // поток файла запроса: закрыть не вышло — убирать нечего
            }
        }
    }

    /**
     * @param pane боковая панель, открытая на узком экране ({@link #pane(String)}),
     *             либо {@code null} — диалог
     * @param file номер файла Разговора для просмотра ({@link #page}) либо
     *             {@code null} — диалог
     * @param get  страница показана на GET: только она может перечитываться
     *             сама — {@code meta refresh} на ответе POST перечитал бы адрес
     *             действия
     */
    private String render(Optional<AssistantConversationId> named, boolean fresh, String pane, Integer file,
                          boolean get, Model model) {
        Optional<AssistantConversation> shown = service.conversation(named, fresh);
        Optional<AssistantTurn> running = service.runningTurn();
        String back = shown.map(conversation -> conversationAddress(conversation.id())).orElse(Addresses.ASSISTANT);
        boolean runningHere = running.isPresent() && shown.isPresent()
                && running.get().conversation().equals(shown.get().id());
        // Файлы — только Администратору (Р7); у Учителя панели файлов нет,
        // и pane=files у него — как без панели (Р1)
        List<ConversationFile> files = service.files(shown.map(AssistantConversation::id)).orElse(null);
        // Просмотр — файл с этим номером в показанном Разговоре; у Учителя
        // и номера вне Разговора — 404 (conversation-file-viewer, Р2)
        ConversationFile viewed = file == null ? null : viewed(files, file);
        // На просмотре pane не действует (Р7)
        String open = viewed != null || PANE_FILES.equals(pane) && files == null ? null : pane;
        model.addAttribute("availability", get ? service.availability() : service.lastAvailability());
        model.addAttribute("awaiting", shown.flatMap(conversation -> service.awaitingReview(conversation.id()))
                .orElse(null));
        model.addAttribute("conversation", shown.orElse(null));
        model.addAttribute("turns", shown
                .map(conversation -> service.turns(conversation.id()).stream().map(turn -> view(turn, back)).toList())
                .orElse(List.of()));
        model.addAttribute("running", running.orElse(null));
        model.addAttribute("pane", open);
        model.addAttribute("dialogAddress", back);
        model.addAttribute("conversationsAddress", withPane(back, PANE_CONVERSATIONS));
        model.addAttribute("filesAddress", withPane(back, PANE_FILES));
        model.addAttribute("files", files);
        model.addAttribute("viewed", viewed);
        // Адрес самообновления — Разговор без якоря: переход на адрес, отличный
        // от текущего только якорем, браузер делает прокруткой и страницу
        // не перечитывает (design.md assistant-refresh-anchor, Р1, Р2); открытая
        // панель переживает самообновление (assistant-three-panes, Р1). На просмотре
        // файла самообновления нет: оно выбрасывало бы из файла (conversation-file-viewer, Р5)
        model.addAttribute("refresh", get && runningHere && viewed == null ? withPane(back, open) : null);
        // Удаление — у показанного Разговора без идущей в нём Реплики; подтверждение
        // называет, что пропадёт несохранённым (Р8)
        model.addAttribute("deletion", shown.isPresent() && !runningHere
                ? confirmation(service.held(shown.get().id()))
                : null);
        model.addAttribute("elsewhere", running.isPresent() && !runningHere ? turnAddress(running.get()) : null);
        model.addAttribute("conversations", service.conversations().stream()
                .map(listed -> new EarlierConversation(listed.summary(), listed.drafts(),
                        LocalDateTime.ofInstant(listed.summary().lastTurnAt(), clock.getZone())))
                .toList());
        return "assistant/page";
    }

    /**
     * Файл показанного Разговора с этим номером; у Учителя ({@code files == null})
     * и номера, которого в Разговоре нет, — 404 (design.md conversation-file-viewer, Р2).
     */
    private static ConversationFile viewed(List<ConversationFile> files, int number) {
        if (files == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return files.stream()
                .filter(listed -> listed.number() == number)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** Открытая боковая панель из адреса; иное значение — как без неё (design.md assistant-three-panes, Р1). */
    static String pane(String requested) {
        return PANE_CONVERSATIONS.equals(requested) || PANE_FILES.equals(requested) ? requested : null;
    }

    /** Адрес страницы с открытой панелью; без панели — тот же адрес. */
    private static String withPane(String address, String pane) {
        if (pane == null) {
            return address;
        }
        return address + (address.contains("?") ? "&" : "?") + "pane=" + pane;
    }

    private TurnView view(AssistantTurn turn, String back) {
        return new TurnView(turn,
                LocalTime.ofInstant(turn.startedAt(), clock.getZone()),
                turn.answer() == null ? null : AnswerMarkdown.html(turn.answer(), back),
                total(turn));
    }

    /** Текст подтверждения удаления Разговора: что пропадёт и что это необратимо. */
    static String confirmation(ConversationContent.Held held) {
        String lost = held.empty() ? "" : " Пропадут несохранённые " + held.words() + ".";
        return "Удалить разговор?" + lost + " Это действие необратимо.";
    }

    private static String total(AssistantTurn turn) {
        if (turn.inputTokens() == null || turn.outputTokens() == null) {
            return null;
        }
        String tokens = turn.inputTokens() + " токенов входа, " + turn.outputTokens() + " выхода";
        return turn.costUsd() == null
                ? tokens
                : tokens + " · $" + turn.costUsd().setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    /** Названный Разговор; не положительный номер — как несуществующий. */
    private static Optional<AssistantConversationId> named(Long conversation) {
        if (conversation == null) {
            return Optional.empty();
        }
        if (conversation <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return Optional.of(new AssistantConversationId(conversation));
    }

    private static String conversationAddress(AssistantConversationId conversation) {
        return Addresses.ASSISTANT + "?conversation=" + conversation.value();
    }

    private static String turnAddress(AssistantTurn turn) {
        return conversationAddress(turn.conversation()) + "#turn-" + turn.id().value();
    }
}
