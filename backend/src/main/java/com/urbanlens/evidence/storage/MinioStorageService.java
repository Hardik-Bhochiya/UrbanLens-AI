package com.urbanlens.evidence.storage;

import com.urbanlens.evidence.config.StorageProperties;
import io.minio.BucketExistsArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "urbanlens.storage.provider", havingValue = "minio", matchIfMissing = true)
public class MinioStorageService implements StorageService {
    private final StorageProperties properties;
    private final AtomicBoolean bucketReady = new AtomicBoolean(false);
    private volatile MinioClient client;

    public MinioStorageService(StorageProperties properties) {
        this.properties = properties;
    }

    @Override
    public String bucket() {
        return properties.bucket();
    }

    @Override
    public void putObject(String objectKey, byte[] content, String contentType) {
        try {
            MinioClient minio = ensureClientAndBucket();
            minio.putObject(PutObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(objectKey)
                    .stream(new ByteArrayInputStream(content), content.length, -1)
                    .contentType(contentType)
                    .build());
        } catch (StorageException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new StorageException("Failed to upload object to MinIO", ex);
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        try {
            MinioClient minio = ensureClientAndBucket();
            minio.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(objectKey)
                    .build());
        } catch (StorageException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new StorageException("Failed to delete object from MinIO", ex);
        }
    }

    @Override
    public String generatePresignedGetUrl(String objectKey, Duration ttl) {
        try {
            MinioClient minio = ensureClientAndBucket();
            int expirySeconds = (int) Math.max(1, Math.min(ttl.toSeconds(), 604800));
            return minio.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(properties.bucket())
                    .object(objectKey)
                    .expiry(expirySeconds, TimeUnit.SECONDS)
                    .build());
        } catch (StorageException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new StorageException("Failed to generate presigned URL from MinIO", ex);
        }
    }

    @Override
    public boolean objectExists(String objectKey) {
        try {
            MinioClient minio = ensureClientAndBucket();
            minio.statObject(StatObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(objectKey)
                    .build());
            return true;
        } catch (ErrorResponseException ex) {
            String code = ex.errorResponse() == null ? "" : ex.errorResponse().code();
            if ("NoSuchKey".equals(code) || "NoSuchObject".equals(code) || "NoSuchBucket".equals(code)) {
                return false;
            }
            throw new StorageException("Failed to inspect object in MinIO", ex);
        } catch (StorageException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new StorageException("Failed to inspect object in MinIO", ex);
        }
    }

    private MinioClient ensureClientAndBucket() {
        MinioClient existing = client;
        if (existing == null) {
            synchronized (this) {
                if (client == null) {
                    if (isBlank(properties.endpoint()) || isBlank(properties.accessKey())
                            || isBlank(properties.secretKey())) {
                        throw new StorageException("MinIO endpoint and credentials are not configured");
                    }
                    client = MinioClient.builder()
                            .endpoint(properties.endpoint().strip())
                            .credentials(properties.accessKey(), properties.secretKey())
                            .build();
                }
                existing = client;
            }
        }
        if (!bucketReady.get()) {
            synchronized (this) {
                if (!bucketReady.get()) {
                    try {
                        boolean exists = existing.bucketExists(BucketExistsArgs.builder()
                                .bucket(properties.bucket())
                                .build());
                        if (!exists) {
                            // MinIO creates buckets private by default (no public read policy).
                            existing.makeBucket(MakeBucketArgs.builder()
                                    .bucket(properties.bucket())
                                    .build());
                        }
                        bucketReady.set(true);
                    } catch (Exception ex) {
                        throw new StorageException("Failed to verify private MinIO bucket", ex);
                    }
                }
            }
        }
        return existing;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
