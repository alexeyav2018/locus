package ru.locus.assignment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.TestDrafts;
import ru.locus.TestLibrary;
import ru.locus.assistant.AssistantConversationId;
import ru.locus.file.FileKey;
import ru.locus.file.FileStorage;
import ru.locus.problem.ConversationScope;
import ru.locus.problem.ExamPart;
import ru.locus.problem.Problem;
import ru.locus.problem.ProblemDraft;
import ru.locus.problem.ProblemDraftContent;
import ru.locus.problem.ProblemDraftRepository;
import ru.locus.problem.ProblemDraftService;
import ru.locus.problem.ProblemId;
import ru.locus.problem.ProblemInUseException;
import ru.locus.problem.ProblemService;
import ru.locus.problem.TextPreview;
import ru.locus.student.StudentId;
import ru.locus.student.StudentService;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.user.Role;

/**
 * Черновик дораспознавания (backfill-skill, design.md, Р2–Р5): заводится
 * только у Задачи, которой можно записать текст, держит только тексты
 * и сомнения, сохраняется записью текста той же Задаче, а Уликой
 * показывает её нынешние PDF.
 *
 * Лежит в пакете Заданий, как {@link ProblemTextFrozenTest}: заморозку
 * даёт ответ Заданий.
 */
class ProblemBackfillDraftTest extends IntegrationTest {

    private static final String CONDITION = "Решите уравнение $x^2 = ⟦9⟧$.";
    private static final String SOLUTION = "Корни $x = \\pm 3$.";

    @Autowired
    private TestConversations conversations;

    @Autowired
    private TestDrafts testDrafts;

    @Autowired
    private ProblemDraftService service;

    @Autowired
    private ProblemDraftRepository repository;

    @Autowired
    private ProblemService problems;

    @Autowired
    private AssignmentService assignments;

    @Autowired
    private StudentService students;

    @Autowired
    private FileStorage storage;

    @Autowired
    private TestAccounts accounts;

    @Autowired
    private TestLibrary library;

    private TestAccounts.Account administrator;
    private AssistantConversationId conversation;
    private TaxonomyNodeId topic;
    private StudentId student;

    @BeforeEach
    void logInAsATeacherWhoIsAlsoAnAdministrator() {
        administrator = accounts.settled(Role.TEACHER, Role.ADMINISTRATOR);
        conversation = conversations.of(administrator);
        LoggedIn.inConversation(administrator, conversation);
        topic = library.topic();
        student = students.create(TestLibrary.unique("Петров Пётр"));
    }

    @AfterEach
    void cleanUp() {
        testDrafts.clearProblemDrafts();
        LoggedIn.nobody();
    }

    /** Сценарий «Черновик заведён». */
    @Test
    void backfillDraftIsBoundToAProblemWithoutTextThatStaysAsItWas() {
        ProblemId problem = library.problem(topic);

        ProblemDraft draft = service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT);

        assertThat(draft.problem()).contains(problem);
        assertThat(draft.version()).isZero();
        assertThat(problems.problem(problem).hasText()).isFalse();
        assertThat(service.drafts()).extracting(ProblemDraft::id).containsExactly(draft.id());
    }

    /** Сценарий «Задача уже с текстом». */
    @Test
    void problemWithTextGetsNoBackfillDraft() {
        ProblemId problem = problems.create(ExamPart.FIRST, List.of(topic), List.of(library.method()), List.of(),
                "Решите $x = 1$.", "Ответ $1$.", null, null);

        assertThatThrownBy(() -> service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("текст уже есть");
        assertThat(service.drafts()).isEmpty();
    }

    /** Сценарий «Задача выдана». */
    @Test
    void issuedProblemGetsNoBackfillDraft() {
        ProblemId problem = library.problem(topic);
        issue(problem);

        assertThatThrownBy(() -> service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT))
                .isInstanceOf(ProblemInUseException.class)
                .hasMessageContaining("вошла в Задания (1)")
                .hasMessageContaining("новой Задачей");
        assertThat(service.drafts()).isEmpty();
    }

    @Test
    void teacherWithoutTheAdministratorRoleIsRefused() {
        ProblemId problem = library.problem(topic);
        LoggedIn.as(accounts.settled(Role.TEACHER));

        assertThatThrownBy(() -> service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT))
                .isInstanceOf(AccessDeniedException.class);
    }

    /** Сценарий «Разметка в черновике дораспознавания» — и при заведении, и при записи. */
    @Test
    void markupInABackfillDraftIsRefused() {
        ProblemId problem = library.problem(topic);
        ProblemDraftContent withTopics = new ProblemDraftContent(null, CONDITION, SOLUTION, null, null,
                null, List.of(topic), null, null, null);

        assertThatThrownBy(() -> service.createBackfill(problem, withTopics, ProblemDraft.Editor.ASSISTANT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("разметка");
        ProblemDraft draft = service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT);

        assertThatThrownBy(() -> service.write(draft.id(), draft.version(),
                new ru.locus.problem.ProblemDraftChange(null, null, null, null, null, null,
                        List.of(topic), null, null, null), ProblemDraft.Editor.OWNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("разметка");
        assertThat(service.draft(draft.id())).as("черновик прежний").isEqualTo(draft);
    }

    /** Сценарий «Текст записан»: та же Задача, прежние PDF — Улики байт в байт. */
    @Test
    void savedBackfillDraftWritesTheTextToItsProblem() {
        ProblemId problem = library.problem(topic);
        Problem before = problems.problem(problem);
        byte[] condition = read(before.conditionFile());
        byte[] solution = read(before.solutionFile());
        ProblemDraft draft = service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT);

        ProblemId saved = service.save(draft.id(), draft.version(), ProblemDraftService.Kind.TEXT);

        assertThat(saved).as("та же Задача, новой нет").isEqualTo(problem);
        Problem after = problems.problem(problem);
        assertThat(after.hasText()).isTrue();
        assertThat(after.text().condition()).as("без пометок").isEqualTo("Решите уравнение $x^2 = 9$.");
        assertThat(after.text().solution()).isEqualTo(SOLUTION);
        assertThat(read(after.text().conditionEvidence())).isEqualTo(condition);
        assertThat(read(after.text().solutionEvidence())).isEqualTo(solution);
        assertThat(after.number()).isEqualTo(before.number());
        assertThat(after.part()).isEqualTo(before.part());
        assertThat(after.topics()).isEqualTo(before.topics());
        assertThat(after.methods()).isEqualTo(before.methods());
        assertThat(problems.problemsOf(topic)).as("новой Задачи нет").hasSize(1);
        assertThat(repository.find(administrator.id(), ConversationScope.all(), draft.id())).as("черновик закрыт").isEmpty();
    }

    /** Сценарий «Задачу выдали после заведения черновика». */
    @Test
    void problemIssuedAfterTheDraftWasCreatedRefusesTheSaveAndKeepsTheDraft() {
        ProblemId problem = library.problem(topic);
        ProblemDraft draft = service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT);
        issue(problem);

        assertThatThrownBy(() -> service.save(draft.id(), draft.version(), ProblemDraftService.Kind.TEXT))
                .isInstanceOf(ProblemInUseException.class);

        assertThat(service.draft(draft.id())).as("черновик остаётся").isEqualTo(draft);
        assertThat(problems.problem(problem).hasText()).isFalse();
    }

    /** Сценарий «Снимком нельзя». */
    @Test
    void backfillDraftIsNotSavedAsASnapshot() {
        ProblemId problem = library.problem(topic);
        ProblemDraft draft = service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT);

        assertThatThrownBy(() -> service.save(draft.id(), draft.version(), ProblemDraftService.Kind.SNAPSHOT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("снимком не сохраняется");

        assertThat(service.draft(draft.id())).isEqualTo(draft);
    }

    /** Улика черновика дораспознавания — страницы нынешних PDF его Задачи (Р5). */
    @Test
    void evidenceOfABackfillDraftIsThePagesOfTheProblemPdfs() {
        ProblemId problem = library.problemWithCondition(topic, TestLibrary.renderablePdf(2));
        ProblemDraft draft = service.createBackfill(problem, texts(), ProblemDraft.Editor.ASSISTANT);

        TextPreview evidence = service.evidence(draft);

        assertThat(evidence.refusal()).isNull();
        assertThat(evidence.condition()).hasSize(2);
        assertThat(evidence.solution()).hasSize(1);
    }

    private static ProblemDraftContent texts() {
        return new ProblemDraftContent(null, CONDITION, SOLUTION, null, null,
                List.of("9 похоже на 8"), null, null, null, null);
    }

    private void issue(ProblemId problem) {
        assignments.issueToStudent(student, List.of(problem), LocalDate.now(), TheoryScope.NONE);
    }

    private byte[] read(FileKey key) {
        return storage.read(key).orElseThrow(() -> new AssertionError("файла нет в хранилище: " + key));
    }
}
