package ru.locus.assistant;

import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Инструменты Помощника над его собственным Разговором (design.md
 * assistant-three-panes, Р4).
 *
 * <p>{@code name_conversation} даёт название Разговору, в котором идёт
 * Реплика, тем же {@link AssistantService#nameConversation}: Разговор берётся
 * из личности вызова, а не из аргумента, обрезку, предел и запись один раз
 * проверяет сервис. Тонкая обёртка рядом с {@link AssistantController}:
 * ни правил, ни проверки прав, ни репозитория (ADR-0056).
 */
@Component
public class AssistantTools implements Tools {

    private final AssistantService service;

    public AssistantTools(AssistantService service) {
        this.service = service;
    }

    /** Ответ инструмента: записанное название. */
    record Named(String title) {
    }

    @Override
    public List<Tool> tools() {
        return List.of(new Tool("name_conversation",
                "Дать название этому Разговору — коротко, о чём он, 2–6 слов, до "
                        + AssistantService.TITLE_LIMIT + " знаков: «Лист по логарифмам», «Поиск на теорему "
                        + "Виета». Учитель видит его в списке Разговоров. Название даётся один раз, в первой "
                        + "реплике; у названного Разговора повторный вызов отклоняется. Ответ — записанное "
                        + "название.",
                Schema.object()
                        .property("title", Schema.string("название Разговора"))
                        .required("title")
                        .build(),
                arguments -> ToolResult.json(new Named(service.nameConversation(arguments.requireString("title"))))));
    }
}
