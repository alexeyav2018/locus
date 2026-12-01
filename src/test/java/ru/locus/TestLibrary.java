package ru.locus;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.springframework.stereotype.Component;
import ru.locus.dictionary.CharacteristicId;
import ru.locus.dictionary.CharacteristicRepository;
import ru.locus.dictionary.SolutionMethodId;
import ru.locus.dictionary.SolutionMethodRepository;
import ru.locus.file.FileKey;
import ru.locus.file.FileStorage;
import ru.locus.file.FileType;
import ru.locus.problem.ExamPart;
import ru.locus.problem.ProblemId;
import ru.locus.problem.ProblemRepository;
import ru.locus.taxonomy.TaxonomyNodeId;
import ru.locus.taxonomy.TaxonomyRepository;
import ru.locus.theory.TheoryMaterialId;
import ru.locus.theory.TheoryMaterialRepository;

/**
 * Обстановка для тестов библиотеки: узлы дерева, записи словарей и Задачи.
 *
 * Заводится через репозитории, а не через сервисы: сервисы требуют прав
 * Администратора и ставят правила, а тесту нужно подготовить обстановку,
 * а не проверить её подготовку. Тем же способом устроен {@link TestAccounts}.
 *
 * Тесты идут на одной базе, поэтому имена здесь неповторяющиеся: имя узла
 * уникально среди братьев, имя записи словаря — на весь словарь.
 */
@Component
public class TestLibrary {

    private final TaxonomyRepository nodes;
    private final SolutionMethodRepository methods;
    private final CharacteristicRepository characteristics;
    private final ProblemRepository problems;
    private final TheoryMaterialRepository materials;
    private final FileStorage storage;

    public TestLibrary(TaxonomyRepository nodes,
                       SolutionMethodRepository methods,
                       CharacteristicRepository characteristics,
                       ProblemRepository problems,
                       TheoryMaterialRepository materials,
                       FileStorage storage) {
        this.nodes = nodes;
        this.methods = methods;
        this.characteristics = characteristics;
        this.problems = problems;
        this.materials = materials;
        this.storage = storage;
    }

    /** Узел без потомков — то есть Тема. */
    public TaxonomyNodeId topic() {
        return nodes.create(unique("Тема"), null);
    }

    /**
     * Тема под указанным узлом.
     *
     * Нужна там, где проверяется обход поддерева: чтобы отличить «нашли
     * потому, что обошли» от «нашли потому, что узел и есть Тема», Задача
     * должна висеть глубже выбранного узла, а не на нём.
     */
    public TaxonomyNodeId topic(TaxonomyNodeId parent) {
        return nodes.create(unique("Тема"), parent);
    }

    /** Узел с потомком — то есть Раздел. */
    public TaxonomyNodeId section() {
        TaxonomyNodeId section = nodes.create(unique("Раздел"), null);
        nodes.create("Потомок", section);
        return section;
    }

    public SolutionMethodId method() {
        return methods.create(unique("Замена переменной"));
    }

    public CharacteristicId characteristic() {
        return characteristics.create(unique("Двойной угол"));
    }

    /** Задача на указанной Теме с одним Методом, без Характеристик. */
    public ProblemId problem(TaxonomyNodeId topic) {
        return problem(topic, method());
    }

    public ProblemId problem(TaxonomyNodeId topic, SolutionMethodId method) {
        return problem(List.of(topic), List.of(method), List.of(), ExamPart.SECOND);
    }

    /**
     * Задача с полной разметкой — для тестов поиска.
     *
     * Отбор различает Задачи по каждому из четырёх условий, поэтому строить
     * обстановку приходится по всем четырём сразу: Задача, у которой Часть
     * всегда одна и та же, не отличит «отобрано по Части» от «отобрано всё».
     */
    public ProblemId problem(List<TaxonomyNodeId> topics,
                             List<SolutionMethodId> methods,
                             List<CharacteristicId> characteristics,
                             ExamPart part) {
        return problems.create(part, storedPdf(), storedPdf(),
                topics, methods, characteristics);
    }

    /**
     * Теоретический материал с приложенным файлом на указанном узле.
     *
     * Узел любой — и Раздел, и Тема: правило «только листья» на теорию
     * не распространяется (ADR-0032), и обстановке незачем притворяться,
     * будто распространяется.
     */
    public TheoryMaterialId material(TaxonomyNodeId node, String title) {
        return materials.create(title, node, storedPdf(), null);
    }

    /** Материал с приложенным файлом, который правда разбирается как PDF, — для страницы просмотра. */
    public TheoryMaterialId material(TaxonomyNodeId node, String title, byte[] pdf) {
        return materials.create(title, node, storage.put(pdf, FileType.PDF), null);
    }

    /** Задача, условие и решение которой — настоящие PDF из одной страницы A4. */
    public ProblemId renderableProblem(TaxonomyNodeId topic) {
        return problems.create(ExamPart.SECOND, stored(renderablePdf(1)), stored(renderablePdf(1)),
                List.of(topic), List.of(method()), List.of());
    }

    /** Задача с заданным PDF условия и пустым листом решения. */
    public ProblemId problemWithCondition(TaxonomyNodeId topic, byte[] condition) {
        return problems.create(ExamPart.SECOND, stored(condition), stored(renderablePdf(1)),
                List.of(topic), List.of(method()), List.of());
    }

    /**
     * Лист A4 с одним чёрным прямоугольником — «содержимым» — в пунктах
     * от левого верхнего угла листа: так обрезка полей у показа ученику
     * (show-trim-fit) видит, где кончается условие.
     */
    public static byte[] a4WithBlock(float left, float top, float width, float height) {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.setNonStrokingColor(0f, 0f, 0f);
                content.addRect(left, PDRectangle.A4.getHeight() - top - height, width, height);
                content.fill();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Материал-ссылка: содержимое бывает и таким. */
    public TheoryMaterialId linkedMaterial(TaxonomyNodeId node, String title) {
        return materials.create(title, node, null, "https://example.org/" + UUID.randomUUID());
    }

    /** Файл, уже лежащий в хранилище, — как если бы его положил сервис. */
    public FileKey storedPdf() {
        return storage.put(pdf(), FileType.PDF);
    }

    /**
     * Содержимое «PDF»: заголовок настоящего PDF и неповторяющийся хвост.
     * Разбирать его никто не будет — система формул не читает, — но байты
     * должны отличаться, чтобы «отдан тот самый файл» что-то проверяло.
     */
    public static byte[] pdf() {
        return ("%PDF-1.4 " + UUID.randomUUID()).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    public FileKey stored(byte[] pdf) {
        return storage.put(pdf, FileType.PDF);
    }

    /**
     * Настоящий PDF из пустых страниц A4 — там, где его разбирают:
     * страница просмотра рисует страницы картинками (ADR-0052),
     * и {@link #pdf()} у неё не разобрался бы.
     */
    public static byte[] renderablePdf(int pages) {
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                document.addPage(new PDPage(PDRectangle.A4));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String unique(String name) {
        return name + "-" + UUID.randomUUID();
    }
}
