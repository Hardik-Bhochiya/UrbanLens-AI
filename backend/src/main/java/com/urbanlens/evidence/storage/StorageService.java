package com.urbanlens.evidence.storage;

import java.time.Duration;

public interface StorageService {
    String bucket();

    void putObject(String objectKey, byte[] content, String contentType);

    void deleteObject(String objectKey);

    String generatePresignedGetUrl(String objectKey, Duration ttl);

    boolean objectExists(String objectKey);
}
