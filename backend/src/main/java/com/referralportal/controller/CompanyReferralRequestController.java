package com.referralportal.controller;

import com.referralportal.dto.ReferralRequestDtos;
import com.referralportal.entity.ReferralRequestResume;
import com.referralportal.service.CompanyReferralRequestService;
import com.referralportal.service.ResumeService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import static com.referralportal.dto.ReferralRequestDtos.ReferrerInboxItem;
import static com.referralportal.dto.ReferralRequestDtos.SeekerRequest;

@RestController
@RequestMapping("/api")
public class CompanyReferralRequestController {

    @Autowired
    private CompanyReferralRequestService referralRequests;

    @Autowired
    private ResumeService resumes;

    @PostMapping("/referral-requests")
    public SeekerRequest create(Authentication auth, @Valid @RequestBody ReferralRequestDtos.CreateRequest input) {
        return referralRequests.create(auth, input);
    }

    @GetMapping("/referral-requests")
    public List<SeekerRequest> seekerRequests(Authentication auth) {
        return referralRequests.seekerRequests(auth);
    }

    @GetMapping("/referral-requests/{requestId}/resume")
    public ResponseEntity<byte[]> resume(Authentication auth, @PathVariable long requestId) {
        ReferralRequestResume resume = resumes.downloadForReferrer(auth, requestId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(resume.getFilename()).build().toString())
                .body(resume.getData());
    }

    @GetMapping("/referral-requests/inbox")
    public List<ReferrerInboxItem> inbox(Authentication auth) {
        return referralRequests.inbox(auth);
    }

    @PostMapping("/referral-requests/{requestId}/accept")
    public Map<String, Object> accept(Authentication auth, @PathVariable long requestId,
            @Valid @RequestBody ReferralRequestDtos.AcceptRequest input) {
        return referralRequests.accept(auth, requestId, input);
    }

    @PostMapping("/referral-requests/{requestId}/decline")
    public Map<String, Object> decline(Authentication auth, @PathVariable long requestId) {
        return referralRequests.decline(auth, requestId);
    }

    @PostMapping("/referral-requests/{requestId}/cancel")
    public Map<String, Object> cancel(Authentication auth, @PathVariable long requestId) {
        return referralRequests.cancel(auth, requestId);
    }

    @PostMapping("/referral-requests/{requestId}/continue")
    public Map<String, Object> continueWithOtherReferrers(Authentication auth, @PathVariable long requestId) {
        return referralRequests.continueWithOtherReferrers(auth, requestId);
    }

    /**
     * Multipart: the optional {@code screenshot} is the evidence an admin reviews before the referral is confirmed.
     * Without it the referral is marked submitted but stays unverified until a screenshot is sent here later.
     */
    @PostMapping(path = "/referral-requests/{requestId}/submitted", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> submitted(Authentication auth, @PathVariable long requestId,
            @RequestParam(value = "screenshot", required = false) MultipartFile screenshot) {
        return referralRequests.markSubmitted(auth, requestId, screenshot);
    }
}