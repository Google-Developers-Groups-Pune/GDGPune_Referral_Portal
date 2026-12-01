package com.referralportal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.referralportal.PdfFixtures;
import com.referralportal.repository.jpa.ResumeFileJpaRepository;
import com.referralportal.user.CurrentUser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

/** Resume uploads are judged by their bytes, not by the filename or the Content-Type the browser sends. */
class ResumeServiceUploadTests {

    private static final byte[] GENUINE_PDF = PdfFixtures.resume("Jane Doe - Backend Engineer");

    /** Has a valid header and an %%EOF trailer, but no catalog, page tree or pages. */
    private static final byte[] FORGED_MARKERS_ONLY = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    /** Hand-written objects with a header and trailer, whose page tree holds no pages. */
    private static final byte[] HAND_WRITTEN_NO_PAGES = ("%PDF-1.7\n"
            + "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"
            + "2 0 obj\n<< /Type /Pages /Kids [] /Count 0 >>\nendobj\n"
            + "xref\n0 3\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n"
            + "trailer\n<< /Size 3 /Root 1 0 R >>\nstartxref\n110\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);

    /** Start of a real JPEG: SOI marker, JFIF APP0 segment, ... EOI marker. */
    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10,
        'J', 'F', 'I', 'F', 0x00, 0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, (byte) 0xFF, (byte) 0xD9};

    /** A .docx is a ZIP archive, which starts with "PK\3\4". */
    private static final byte[] DOCX = {'P', 'K', 0x03, 0x04, 0x14, 0x00, 0x06, 0x00, 0x08, 0x00,
        '[', 'C', 'o', 'n', 't', 'e', 'n', 't', '_', 'T', 'y', 'p', 'e', 's', ']', '.', 'x', 'm', 'l'};

    private final Authentication auth = mock(Authentication.class);
    private ResumeFileJpaRepository resumes;
    private ResumeService service;

    @BeforeEach
    void setUp() {
        UserService users = mock(UserService.class);
        when(users.current(auth)).thenReturn(new CurrentUser(42L, "Seeker", "seeker@example.test", "password"));
        resumes = mock(ResumeFileJpaRepository.class);
        service = new ResumeService();
        ReflectionTestUtils.setField(service, "users", users);
        ReflectionTestUtils.setField(service, "resumes", resumes);
    }

    @Test
    void acceptsGenuinePdf() {
        assertDoesNotThrow(() -> service.upload(auth, pdfUpload("resume.pdf", "application/pdf", GENUINE_PDF)));

        verify(resumes).upsert(eq(42L), eq("resume.pdf"), eq("application/pdf"), eq((long) GENUINE_PDF.length),
                anyString(), eq(GENUINE_PDF), any());
    }

    @Test
    void acceptsGenuinePdfWithBytesAfterEofMarker() {
        byte[] padded = Arrays.copyOf(GENUINE_PDF, GENUINE_PDF.length + 200); // some writers pad after %%EOF

        assertDoesNotThrow(() -> service.upload(auth, pdfUpload("resume.pdf", "application/pdf", padded)));
    }

    @Test
    void acceptsGenuinePdfSentWithWrongContentTypeAndStoresItAsPdf() {
        assertDoesNotThrow(() -> service.upload(auth, pdfUpload("resume.pdf", "application/octet-stream", GENUINE_PDF)));
        assertDoesNotThrow(() -> service.upload(auth, pdfUpload("resume.pdf", "text/plain", GENUINE_PDF)));

        verify(resumes, times(2)).upsert(anyLong(), anyString(), eq("application/pdf"), anyLong(),
                anyString(), any(), any());
    }

    @Test
    void rejectsForgedPayloadWithOnlyHeaderAndEofMarker() {
        // Regression (PR #10 review): header + %%EOF used to be enough to be stored as a resume.
        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", FORGED_MARKERS_ONLY));
    }

    @Test
    void rejectsPdfStructureWithoutPages() {
        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", HAND_WRITTEN_NO_PAGES));
        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", PdfFixtures.withoutPages()));
    }

    @Test
    void rejectsPasswordProtectedPdf() throws IOException {
        byte[] locked;
        try (PDDocument document = Loader.loadPDF(GENUINE_PDF); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-secret", "user-secret", new AccessPermission());
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            document.save(out);
            locked = out.toByteArray();
        }

        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", locked));
    }

    @Test
    void rejectsTextFileRenamedToPdf() {
        byte[] text = "Jane Doe\nBackend engineer\nSkills: Java, SQL\n".getBytes(StandardCharsets.UTF_8);

        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", text));
    }

    @Test
    void rejectsTextFileThatOnlyStartsWithPdfHeader() {
        byte[] fake = "%PDF-1.7 this is just a text file pretending to be a PDF\n".getBytes(StandardCharsets.US_ASCII);

        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", fake));
    }

    @Test
    void rejectsJpgRenamedToPdf() {
        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("photo.pdf", "application/pdf", JPG));
    }

    @Test
    void rejectsWordDocumentRenamedToPdf() {
        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", DOCX));
    }

    @Test
    void rejectsNonPdfContentEvenWithPdfExtensionAndWrongContentType() {
        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "image/jpeg", JPG));
        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                pdfUpload("resume.pdf", "text/plain", "plain text".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void rejectsPdfHeaderWithoutVersion() {
        byte[] noVersion = "%PDF-x.y\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", noVersion));
    }

    @Test
    void rejectsTruncatedPdf() {
        byte[] truncated = Arrays.copyOf(GENUINE_PDF, GENUINE_PDF.length / 3); // header kept, pages and trailer cut off

        assertRejected(HttpStatus.UNSUPPORTED_MEDIA_TYPE, pdfUpload("resume.pdf", "application/pdf", truncated));
    }

    @Test
    void rejectsEmptyAndMissingFiles() {
        assertRejected(HttpStatus.BAD_REQUEST, pdfUpload("resume.pdf", "application/pdf", new byte[0]));

        ResponseStatusException missing = assertThrows(ResponseStatusException.class, () -> service.upload(auth, null));
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void keepsFiveMegabyteLimit() {
        byte[] tooBig = Arrays.copyOf(GENUINE_PDF, 5 * 1024 * 1024 + 1);

        assertRejected(HttpStatus.PAYLOAD_TOO_LARGE, pdfUpload("resume.pdf", "application/pdf", tooBig));
    }

    private void assertRejected(HttpStatus expected, MockMultipartFile file) {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> service.upload(auth, file));

        assertThat(exception.getStatusCode()).isEqualTo(expected);
        verify(resumes, never()).upsert(anyLong(), anyString(), anyString(), anyLong(), anyString(), any(), any());
    }

    private static MockMultipartFile pdfUpload(String filename, String contentType, byte[] content) {
        return new MockMultipartFile("file", filename, contentType, content);
    }
}
