package com.urbanlens.evidence.storage;

import com.urbanlens.evidence.config.StorageProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "urbanlens.storage.provider", havingValue = "local")
public class LocalStorageService implements StorageService {
    private final StorageProperties properties;
    private final Path baseDir;

    public LocalStorageService(StorageProperties properties) {
        this.properties = properties;
        this.baseDir = Path.of(properties.localBasePath()).toAbsolutePath().normalize();
    }

    @Override
    public String bucket() {
        return properties.bucket();
    }

    @Override
    public void putObject(String objectKey, byte[] content, String contentType) {
        Path target = resolveSafe(objectKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException ex) {
            throw new StorageException("Failed to write object to local storage", ex);
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        Path target = resolveSafe(objectKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            throw new StorageException("Failed to delete object from local storage", ex);
        }
    }

    @Override
    public String generatePresignedGetUrl(String objectKey, Duration ttl) {
        resolveSafe(objectKey);
        long expiresAt = Instant.now().plus(ttl).getEpochSecond();
        String sig = signPlaceholder(objectKey + ":" + expiresAt);
        return "local://evidence/" + properties.bucket() + "/" + objectKey
                + "?expires=" + expiresAt + "&sig=" + sig;
    }

    @Override
    public boolean objectExists(String objectKey) {
        return Files.exists(resolveSafe(objectKey));
    }

    private Path resolveSafe(String objectKey) {
        if (objectKey == null || objectKey.isBlank() || objectKey.contains("..")) {
            throw new StorageException("Invalid storage object key");
        }
        Path resolved = baseDir.resolve(properties.bucket()).resolve(objectKey).normalize();
        Path bucketRoot = baseDir.resolve(properties.bucket()).normalize();
        if (!resolved.startsWith(bucketRoot)) {
            throw new StorageException("Storage path escapes configured bucket root");
        }
        return resolved;
    }

    private static String signPlaceholder(String payload) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
