package com.ajoring.api.member;

import com.ajoring.api.member.dto.KycDocumentResponse;
import com.ajoring.api.shared.error.BusinessException;
import com.ajoring.api.shared.error.ErrorCode;
import com.ajoring.api.shared.error.NotFoundException;
import com.ajoring.api.shared.security.AuthPrincipal;
import com.ajoring.api.shared.storage.FileStorage;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Set;

@Service
public class KycDocumentService {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "application/pdf");

    private final KycDocumentRepository documents;
    private final MemberService memberService;
    private final FileStorage storage;
    private final MemberMapper mapper;

    public KycDocumentService(KycDocumentRepository documents, MemberService memberService,
                              FileStorage storage, MemberMapper mapper) {
        this.documents = documents;
        this.memberService = memberService;
        this.storage = storage;
        this.mapper = mapper;
    }

    @Transactional
    public KycDocumentResponse upload(AuthPrincipal caller, Long memberId, KycDocumentType type, MultipartFile file) {
        Member member = memberService.requireAccessibleMember(caller, memberId);

        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "A file is required");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "File must be 5MB or smaller");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_TYPES.contains(contentType)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Only JPEG, PNG or PDF files are allowed");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read upload", e);
        }

        FileStorage.StoredFile stored = storage.store(bytes, file.getOriginalFilename(), contentType);
        KycDocument document = KycDocument.create(
                member.getId(), type, stored.storageKey(), file.getOriginalFilename(), contentType, stored.sizeBytes());
        documents.save(document);
        return mapper.toResponse(document);
    }

    @Transactional(readOnly = true)
    public List<KycDocumentResponse> list(AuthPrincipal caller, Long memberId) {
        memberService.requireAccessibleMember(caller, memberId);
        return documents.findByMemberIdOrderByUploadedAtDesc(memberId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public DownloadableDocument download(AuthPrincipal caller, Long memberId, Long documentId) {
        memberService.requireAccessibleMember(caller, memberId);
        KycDocument document = documents.findByIdAndMemberId(documentId, memberId)
                .orElseThrow(() -> new NotFoundException("Document not found"));
        return new DownloadableDocument(storage.load(document.getStorageKey()),
                document.getContentType(), document.getOriginalName());
    }

    public record DownloadableDocument(Resource resource, String contentType, String filename) {
    }
}
