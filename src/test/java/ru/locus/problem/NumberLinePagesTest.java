package ru.locus.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.locus.Browser;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.TestLibrary;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.Role;

/**
 * Числовая прямая на страницах (design.md изменения {@code figure-number-line},
 * Р4–Р6): Задача с блоком заводится формой, неразбираемый блок — отказ
 * со строкой текста, пометки в блоке черновика не доходят до Задачи,
 * подсказка языка у полей текста, строка списка черновиков называет
 * рисунок словом, страница отрисовки черновика — картинкой.
 */
class NumberLinePagesTest extends IntegrationTest {

    private static final String CONDITION = "Решите неравенство $\\frac{x+3}{x(x+2)} \\le 0$.";
    private static final String SOLUTION = """
            Отметим точки на прямой.

            ```numberline
            точка -3 закрашена
            точка -2 выколота
            точка 0 выколота
            знаки - + - +
            штриховка до -3
            штриховка от -2 до 0
            ```

            Ответ: $(-\\infty; -3] \\cup (-2; 0)$.""";
    private static final CropFrame FRAME = new CropFrame(0.1, 0.1, 0.5, 0.5);

    @LocalServerPort
    private int port;

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    @Autowired
    private ProblemService problems;

    @Autowired
    private ProblemDraftService drafts;

    @Autowired
    private ProblemDraftRepository draftRepository;

    @Autowired
    private AssemblyDraftService assemblyDrafts;

    private TestAccounts.Account administrator;
    private AssistantConversationId conversation;

    @BeforeEach
    void administratorLoggedIn() {
        administrator = accounts.settled(Role.ADMINISTRATOR);
        conversation = conversations.of(administrator);
        LoggedIn.inConversation(administrator, conversation);
    }

    @AfterEach
    void cleanUp() {
        testDrafts.clearProblemDrafts();
        LoggedIn.nobody();
    }

    /** Сценарий «Прямая метода интервалов»: Задача с блоком в решении сохраняется формой. */
    @Test
    void problemWithANumberLineIsCreatedByTheForm() {
        TaxonomyNodeId topic = library.topic();

        Browser.Page created = browser().postMultipart("/problems", fields(topic, CONDITION, SOLUTION), List.of());

        assertThat(created.status()).isEqualTo(302);
        assertThat(problems.problemsOf(topic)).singleElement()
                .satisfies(problem -> assertThat(problem.text().solution()).isEqualTo(SOLUTION));
    }

    /** Сценарий «Опечатка в слове»: пятая строка условия — отказ со строкой 5, Задачи нет. */
    @Test
    void typoInTheBlockIsRefusedNamingTheLineOfText() {
        TaxonomyNodeId topic = library.topic();
        String condition = "Решите неравенство.\n\n```numberline\nточка -3 закрашена\nточка 2 закршена\n```";

        Browser.Page refused = browser().postMultipart("/problems", fields(topic, condition, SOLUTION), List.of());

        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body()).contains("Строка 5").contains("точка 2 закршена");
        assertThat(problems.problemsOf(topic)).isEmpty();
    }

    /** Сценарий «Подсказка в форме»: образец блока у полей текста заведения и правки. */
    @Test
    void hintIsBesideTheTextFields() {
        assertThat(browser().get("/problems/new").body())
                .contains("Как нарисовать числовую прямую")
                .contains("```numberline")
                .as("подсказка графика рядом (figure-graph)")
                .contains("Как нарисовать график")
                .contains("```graph");
        ProblemId withText = problems.create(ExamPart.SECOND, List.of(library.topic()), List.of(library.method()),
                List.of(), CONDITION, SOLUTION, null, null);
        assertThat(browser().get("/problems/" + withText.value() + "/edit").body())
                .contains("Как нарисовать числовую прямую", "Как нарисовать график");
    }

    /**
     * Сценарии «Сомнительная точка на рисунке», «Подсветки нет в Задаче»,
     * «Подсказка на вычитке».
     */
    @Test
    void doubtfulPointIsRenderedOnTheDraftAndDroppedFromTheProblem() throws IOException {
        String condition = "Решите неравенство.\n\n```numberline\nточка ⟦-2⟧ выколота\nточка 0 закрашена\n```";
        ProblemDraft draft = draft(condition);
        Browser admin = browser();

        String page = admin.get(address(draft)).body();
        assertThat(page).as("отрисовка без отказа").contains("alt=\"Условие, страница 1\"")
                .doesNotContain("Строка 4");
        assertThat(page).contains("Как нарисовать числовую прямую", "Как нарисовать график");
        assertThat(admin.get("/problems/intake").body()).contains("Решите неравенство.")
                .doesNotContain("точка -2 выколота");

        Browser.Page saved = admin.postForm(address(draft) + "/problem", form(draft));

        assertThat(saved.status()).isEqualTo(302);
        Problem created = problems.problemsOf(draft.content().topics().get(0)).get(0);
        assertThat(created.text().condition()).contains("точка -2 выколота").doesNotContain("⟦", "⟧");
    }

    /** Сценарий «Условие начинается рисунком»: строка списка — словом, без строк блока. */
    @Test
    void listRowNamesALeadingFigureWithAWord() throws IOException {
        draft("```numberline\nточка 1 закрашена\n```\nРешите неравенство.");

        assertThat(browser().get("/problems/intake").body()).contains("[рисунок]").doesNotContain("точка 1 закрашена");
    }

    /** Страница отрисовки черновика картинкой — та, что отдаст инструмент Помощника (Р5). */
    @Test
    void renderingPageIsAPictureAndRefusalsNameTheirCause() throws IOException {
        ProblemDraft draft = draft("Решите.\n```numberline\nточка ⟦1⟧ закрашена\n```");

        byte[] jpeg = drafts.renderingPage(draft.id(), ProblemSlot.CONDITION, 1);

        assertThat(jpeg).startsWith((byte) 0xFF, (byte) 0xD8);
        assertThatThrownBy(() -> drafts.renderingPage(draft.id(), ProblemSlot.CONDITION, 2))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("нет страницы 2");
        ProblemDraft broken = draft("Решите.\n```numberline\nточка 1 закршена\n```");
        assertThatThrownBy(() -> drafts.renderingPage(broken.id(), ProblemSlot.CONDITION, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Строка 3");
    }

    private ProblemDraft draft(String condition) throws IOException {
        AssemblyDraft photo = assemblyDrafts.attach(conversation, List.of(new AssemblyDraftService.Source("лист.png", new ByteArrayInputStream(AssemblyDraftServiceTest.png())))).getFirst();
        PdfAssemblyOrder framed = new PdfAssemblyOrder(List.of(new PdfAssemblyOrder.Line(photo.id(), 1, 1, FRAME)));
        return drafts.create(new ProblemDraftContent(ExamPart.SECOND, condition, SOLUTION, framed, framed,
                List.of("не видно, закрашена ли"), List.of(library.topic()), List.of(library.method()), List.of(),
                List.of()), ProblemDraft.Editor.ASSISTANT);
    }

    /** Поля формы вычитки, как их шлёт браузер, — хранимое без изменений. */
    private static List<Map.Entry<String, String>> form(ProblemDraft draft) {
        ProblemDraftContent content = draft.content();
        List<Map.Entry<String, String>> fields = new ArrayList<>();
        fields.add(Map.entry("version", String.valueOf(draft.version())));
        fields.add(Map.entry("part", content.part().name()));
        content.topics().forEach(topic -> fields.add(Map.entry("topics", String.valueOf(topic.value()))));
        content.methods().forEach(method -> fields.add(Map.entry("methodIds", String.valueOf(method.value()))));
        fields.add(Map.entry("conditionText", content.conditionText()));
        fields.add(Map.entry("solutionText", content.solutionText()));
        for (String slot : List.of("condition", "solution")) {
            PdfAssemblyOrder order = slot.equals("condition") ? content.condition() : content.solution();
            for (PdfAssemblyOrder.Line line : order.lines()) {
                fields.add(Map.entry(slot + "Draft", String.valueOf(line.draft().value())));
                fields.add(Map.entry(slot + "From", String.valueOf(line.from())));
                fields.add(Map.entry(slot + "To", String.valueOf(line.to())));
                fields.add(Map.entry(slot + "Crop", line.frame() == null ? "" : line.frame().formValue()));
            }
        }
        return fields;
    }

    private Map<String, String> fields(TaxonomyNodeId topic, String condition, String solution) {
        return Map.of(
                "part", ExamPart.SECOND.name(),
                "topics", String.valueOf(topic.value()),
                "methodIds", String.valueOf(library.method().value()),
                "kind", "TEXT",
                "conditionText", condition,
                "solutionText", solution);
    }

    private static String address(ProblemDraft draft) {
        return "/problems/intake/" + draft.id().value();
    }

    private Browser browser() {
        Browser browser = new Browser(port);
        browser.logIn(administrator.login(), administrator.password());
        return browser;
    }
}
