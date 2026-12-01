package ru.locus.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ResponseStatusException;

/**
 * Страницы PDF из хранилища — на файловой реализации: отрисовку проверяет
 * {@link PdfPagesTest}, здесь — что ключ доходит до содержимого и что
 * отсутствующий файл не ошибка.
 */
class FilePagesTest {

    @TempDir
    Path directory;

    private FileStorage storage;
    private FilePages pages;

    @BeforeEach
    void setUp() {
        storage = new LocalFileStorage(directory, new LinkSignature("секрет для теста"), Duration.ofMinutes(10),
                Clock.systemUTC());
        pages = new FilePages(storage);
    }

    @Test
    void storedPdfIsOutlinedAndRendered() throws IOException {
        FileKey key = storage.put(PdfPagesTest.pdf(2, PDRectangle.A4, 0), FileType.PDF);

        assertThat(pages.outline(key)).hasValueSatisfying(outline -> assertThat(outline.pages()).isEqualTo(2));
        assertThat(pages.page(key, 2)).isPresent();
        assertThat(pages.page(key, 3)).isEmpty();
    }

    @Test
    void missingFileIsEmpty() throws IOException {
        FileKey key = storage.put(PdfPagesTest.pdf(1, PDRectangle.A4, 0), FileType.PDF);
        storage.delete(key);

        assertThat(pages.outline(key)).isEmpty();
        assertThat(pages.page(key, 1)).isEmpty();
    }

    @Test
    void etagIsStableForTheKeyAndDoesNotRevealIt() throws IOException {
        FileKey key = storage.put(PdfPagesTest.pdf(1, PDRectangle.A4, 0), FileType.PDF);
        FileKey replaced = storage.put(PdfPagesTest.pdf(1, PDRectangle.A4, 0), FileType.PDF);

        assertThat(pages.etag(key)).isEqualTo(pages.etag(key));
        assertThat(pages.etag(key)).isNotEqualTo(pages.etag(replaced));
        assertThat(pages.etag(key)).doesNotContain(key.value().substring(0, 8));
    }

    /** Картинка показа ученику (show-trim-fit, Р4): своя метка кэша и тот же 304 и 404. */
    @Test
    void shownImageHasItsOwnTagAndAnswersLikeTheViewerImage() throws IOException {
        FileKey key = storage.put(PdfPagesTest.pdf(1, PDRectangle.A4, 0), FileType.PDF);

        ResponseEntity<byte[]> shown = pages.shownImage(key, 1, request(null));

        assertThat(shown.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_JPEG);
        assertThat(shown.getBody()).isNotEmpty();
        String tag = shown.getHeaders().getETag();
        assertThat(tag).isNotEqualTo(pages.image(key, 1, request(null)).getHeaders().getETag());

        ServletWebRequest again = request(tag);
        assertThat(pages.shownImage(key, 1, again)).isNull();
        assertThat(again.getResponse().getStatus()).isEqualTo(304);

        assertThatThrownBy(() -> pages.shownImage(key, 2, request(null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        FileKey picture = storage.put(new byte[] {1, 2, 3}, FileType.PNG);
        assertThatThrownBy(() -> pages.shownImage(picture, 1, request(null)))
                .isInstanceOf(ResponseStatusException.class);
    }

    private static ServletWebRequest request(String ifNoneMatch) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        if (ifNoneMatch != null) {
            request.addHeader("If-None-Match", ifNoneMatch);
        }
        return new ServletWebRequest(request, new MockHttpServletResponse());
    }
}
