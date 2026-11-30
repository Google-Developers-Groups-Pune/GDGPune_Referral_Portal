package com.referralportal.service;

import com.referralportal.dto.ResumeDtos.ResumeInfo;
import com.referralportal.entity.ReferralRequestResume;
import com.referralportal.entity.ResumeFile;
import com.referralportal.repository.jpa.ResumeFileJpaRepository;
import com.referralportal.repository.jpa.ReferralRequestResponseJpaRepository;
import com.referralportal.repository.jpa.ReferralRequestResumeJpaRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Upload, read, and remove the signed-in seeker's own resume. One PDF per user, stored in MySQL. */
@Service
public class ResumeService {

    private static final long MAX_BYTES = 5L * 1024 * 1024; // 5 MB
    private static final String PDF = "application/pdf";
    private static final byte[] PDF_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    private UserService users;
    @Autowired
    private ResumeFileJpaRepository resumes;
    @Autowired
    private ReferralRequestResponseJpaRepository responses;
    @Autowired
    private ReferralRequestResumeJpaRepository requestResumes;

    @Transactional
    public void upload(Authentication auth, MultipartFile file) {
        long userId = users.current(auth).id();
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a PDF file to upload.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Resume must be 5 MB or smaller.");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read the uploaded file.");
        }
        if (!isPdfDocument(data)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Only PDF resumes are accepted.");
        }
        Instant uploadedAt = Instant.now();
        resumes.upsert(userId, safeName(file.getOriginalFilename()), PDF, data.length,
                sha256(data), data, uploadedAt);
    }

    public ReferralRequestResume downloadForReferrer(Authentication auth, long requestId) {
        long referrerId = users.current(auth).id();
        var response = responses.findByRequestIdAndReferrerId(requestId, referrerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "You were not invited to this referral request."));
        var request = response.getRequest();
        boolean pendingAndOpen = "pending".equals(response.getStatus())
            && "open".equals(request.getStatus())
            && request.getExpiresAt().isAfter(Instant.now());
        boolean accepted = Set.of("accepted", "submitted", "confirmed").contains(response.getStatus());
        if (!pendingAndOpen && !accepted) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "The resume is available only while your response is pending or accepted.");
        }
        if (!request.isShareSeekerResume()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No resume was included with this request.");
        }
        return requestResumes.findById(requestId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No resume was included with this request."));
    }

    public ResumeFile download(Authentication auth) {
        long userId = users.current(auth).id();
        return resumes.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No resume uploaded yet."));
    }

    public Optional<ResumeInfo> info(Authentication auth) {
        long userId = users.current(auth).id();
        return resumes.findMetaByUser_Id(userId).map(meta -> new ResumeInfo(
                meta.getFilename(), meta.getContentType(), meta.getSizeBytes(), meta.getUploadedAt().toString()));
    }

    @Transactional
    public void delete(Authentication auth) {
        long userId = users.current(auth).id();
        requestResumes.deleteBySeekerId(userId);
        resumes.deleteByUserId(userId);
    }

    /**
     * Judges the bytes, never the filename or the browser's Content-Type. The file must start with the header
     * "%PDF-&lt;major&gt;.&lt;minor&gt;" (a quick reject for text, images and Word files renamed to .pdf), and PDFBox must
     * then parse it as a document with at least one readable page. Markers alone are not enough: a forged
     * "%PDF-1.7\n%%EOF" has the right header and trailer but no catalog or pages, so it fails to parse.
     * Password-protected PDFs are rejected too, since referrers could not open them.
     */
    private static boolean isPdfDocument(byte[] data) {
        int versionAt = PDF_HEADER.length;
        if (data.length < versionAt + 3 || !matchesAt(data, PDF_HEADER, 0)) {
            return false;
        }
        if (!isDigit(data[versionAt]) || data[versionAt + 1] != '.' || !isDigit(data[versionAt + 2])) {
            return false;
        }
        try (PDDocument document = Loader.loadPDF(data)) {
            return document.getNumberOfPages() > 0 && document.getPage(0) != null;
        } catch (IOException | RuntimeException e) {
            // Unparseable, encrypted, or a page tree that does not hold together: not an acceptable PDF.
            return false;
        }
    }

    private static boolean matchesAt(byte[] data, byte[] expected, int offset) {
        for (int i = 0; i < expected.length; i++) {
            if (data[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isDigit(byte b) {
        return b >= '0' && b <= '9';
    }

    private static String safeName(String original) {
        if (original == null || original.isBlank()) {
            return "resume.pdf";
        }
        String name = original.replaceAll(".*[/\\\\]", "").trim();
        if (name.isBlank()) {
            name = "resume.pdf";
        }
        if (!name.toLowerCase().endsWith(".pdf")) {
            name = name + ".pdf";
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
