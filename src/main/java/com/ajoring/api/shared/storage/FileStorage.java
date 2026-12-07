package com.ajoring.api.shared.storage;

import org.springframework.core.io.Resource;

/**
 * Abstraction over where uploaded files live (Strategy pattern). The local-disk
 * implementation is used in dev; a cloud-object-store implementation can replace
 * it without touching callers.
 */
public interface FileStorage {

    StoredFile store(byte[] content, String originalName, String contentType);

    Resource load(String storageKey);

    /** Metadata returned after storing a file. */
    record StoredFile(String storageKey, long sizeBytes) {
    }
}
