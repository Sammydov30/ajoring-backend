package com.ajoring.api.member;

import com.ajoring.api.member.KycDocumentService.DownloadableDocument;
import com.ajoring.api.member.dto.KycDocumentResponse;
import com.ajoring.api.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/members/{memberId}/kyc-documents")
@Tag(name = "KYC documents")
@SecurityRequirement(name = "bearerAuth")
public class KycDocumentController {

    private final KycDocumentService documentService;

    public KycDocumentController(KycDocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload a KYC document (JPEG, PNG or PDF; max 5MB)")
    public KycDocumentResponse upload(@AuthenticationPrincipal AuthPrincipal caller,
                                      @PathVariable UUID memberId,
                                      @RequestParam("type") KycDocumentType type,
                                      @RequestParam("file") MultipartFile file) {
        return documentService.upload(caller, memberId, type, file);
    }

    @GetMapping
    @Operation(summary = "List a member's KYC documents")
    public List<KycDocumentResponse> list(@AuthenticationPrincipal AuthPrincipal caller,
                                          @PathVariable UUID memberId) {
        return documentService.list(caller, memberId);
    }

    @GetMapping("/{documentId}/content")
    @Operation(summary = "Download a KYC document's file")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal AuthPrincipal caller,
                                             @PathVariable UUID memberId,
                                             @PathVariable Long documentId) {
        DownloadableDocument doc = documentService.download(caller, memberId, documentId);
        MediaType mediaType = doc.contentType() != null
                ? MediaType.parseMediaType(doc.contentType())
                : MediaType.APPLICATION_OCTET_STREAM;
        String filename = doc.filename() != null ? doc.filename() : "document";
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(filename).build().toString())
                .body(doc.resource());
    }
}
