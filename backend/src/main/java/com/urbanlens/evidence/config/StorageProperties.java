package com.urbanlens.evidence.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "urbanlens.storage")
public record StorageProperties(
        String provider,
        String endpoint,
        String accessKey,
        String secretKey,
        String bucket,
        String localBasePath,
        long maxFileSizeBytes,
        int maxWidthPx,
        int maxHeightPx,
        int minWidthPx,
        int minHeightPx,
        int maxImagesPerComplaint,
        Duration presignedUrlTtl,
        Duration exifMaxAge,
        double exifMaxDistanceMeters) {

    public StorageProperties {
        provider = provider == null || provider.isBlank() ? "minio" : provider.strip().toLowerCase();
        bucket = bucket == null || bucket.isBlank() ? "urbanlens-evidence" : bucket.strip();
        localBasePath = localBasePath == null || localBasePath.isBlank() ? "./data/evidence" : localBasePath.strip();
        maxFileSizeBytes = maxFileSizeBytes <= 0 ? 5L * 1024L * 1024L : maxFileSizeBytes;
        maxWidthPx = maxWidthPx <= 0 ? 6000 : maxWidthPx;
        maxHeightPx = maxHeightPx <= 0 ? 6000 : maxHeightPx;
        minWidthPx = minWidthPx <= 0 ? 200 : minWidthPx;
        minHeightPx = minHeightPx <= 0 ? 200 : minHeightPx;
        maxImagesPerComplaint = maxImagesPerComplaint <= 0 ? 5 : maxImagesPerComplaint;
        presignedUrlTtl = presignedUrlTtl == null || presignedUrlTtl.isNegative() || presignedUrlTtl.isZero()
                ? Duration.ofMinutes(5) : presignedUrlTtl;
        exifMaxAge = exifMaxAge == null || exifMaxAge.isNegative() || exifMaxAge.isZero()
                ? Duration.ofDays(7) : exifMaxAge;
        exifMaxDistanceMeters = exifMaxDistanceMeters <= 0 ? 2000.0 : exifMaxDistanceMeters;
    }
}
