package com.urbanlens.evidence.service;

import com.drew.imaging.ImageMetadataReader;
import com.drew.lang.GeoLocation;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;
import com.drew.metadata.exif.GpsDirectory;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.common.ValidationIssue;
import com.urbanlens.evidence.config.StorageProperties;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ImageValidationService {
    private static final byte[] PNG_MAGIC = new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private final StorageProperties properties;

    public ImageValidationService(StorageProperties properties) {
        this.properties = properties;
    }

    public ValidatedImage validate(UUID complaintId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw invalidImage("file", "NotEmpty");
        }
        if (file.getSize() > properties.maxFileSizeBytes()) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw invalidImage("file", "Unreadable");
        }
        if (bytes.length == 0) {
            throw invalidImage("file", "NotEmpty");
        }
        if (bytes.length > properties.maxFileSizeBytes()) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE);
        }

        DetectedFormat format = detectFormat(bytes);
        if (format == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_IMAGE,
                    List.of(new ValidationIssue("file", "UnsupportedImageFormat")));
        }

        BufferedImage decoded = decodeImage(bytes);
        int width = decoded.getWidth();
        int height = decoded.getHeight();
        if (width <= 0 || height <= 0) {
            throw invalidImage("file", "InvalidDimensions");
        }
        if (width > properties.maxWidthPx() || height > properties.maxHeightPx()) {
            throw invalidImage("file", "DimensionsExceedLimit");
        }

        String sanitizedFilename = sanitizeFilename(file.getOriginalFilename(), format.extension());
        String objectKey = "complaints/" + complaintId + "/" + UUID.randomUUID() + "." + format.extension();
        byte[] sha256 = sha256(bytes);
        ExifMetadata exif = extractExif(bytes);

        return new ValidatedImage(
                bytes,
                objectKey,
                sanitizedFilename,
                format.mediaType(),
                bytes.length,
                sha256,
                width,
                height,
                exif);
    }

    private static DetectedFormat detectFormat(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return new DetectedFormat("image/jpeg", "jpg");
        }
        if (bytes.length >= PNG_MAGIC.length) {
            boolean matches = true;
            for (int i = 0; i < PNG_MAGIC.length; i++) {
                if (bytes[i] != PNG_MAGIC[i]) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                return new DetectedFormat("image/png", "png");
            }
        }
        return null;
    }

    private static BufferedImage decodeImage(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw invalidImage("file", "CorruptImage");
            }
            return image;
        } catch (IOException ex) {
            throw invalidImage("file", "CorruptImage");
        }
    }

    private static ExifMetadata extractExif(byte[] bytes) {
        try {
            Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(bytes));
            Instant capturedAt = null;
            ExifSubIFDDirectory subIfd = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
            if (subIfd != null) {
                Date originalDate = subIfd.getDateOriginal(TimeZone.getTimeZone("UTC"));
                if (originalDate != null) {
                    capturedAt = originalDate.toInstant();
                }
            }
            if (capturedAt == null) {
                ExifIFD0Directory ifd0 = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
                if (ifd0 != null) {
                    Date date = ifd0.getDate(ExifIFD0Directory.TAG_DATETIME, TimeZone.getTimeZone("UTC"));
                    if (date != null) {
                        capturedAt = date.toInstant();
                    }
                }
            }

            Double latitude = null;
            Double longitude = null;
            GpsDirectory gps = metadata.getFirstDirectoryOfType(GpsDirectory.class);
            if (gps != null) {
                GeoLocation location = gps.getGeoLocation();
                if (location != null && !location.isZero()
                        && Double.isFinite(location.getLatitude())
                        && Double.isFinite(location.getLongitude())
                        && location.getLatitude() >= -90.0 && location.getLatitude() <= 90.0
                        && location.getLongitude() >= -180.0 && location.getLongitude() <= 180.0) {
                    latitude = location.getLatitude();
                    longitude = location.getLongitude();
                }
            }

            boolean exifPresent = subIfd != null || gps != null || capturedAt != null || latitude != null;
            return new ExifMetadata(exifPresent, capturedAt, latitude, longitude);
        } catch (Exception ignored) {
            // Missing or unreadable EXIF must never reject a valid civic complaint image.
            return new ExifMetadata(false, null, null, null);
        }
    }

    private static String sanitizeFilename(String raw, String fallbackExtension) {
        if (raw == null || raw.isBlank()) {
            return "upload." + fallbackExtension;
        }
        String name = raw.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\p{Cntrl}]", "").strip();
        if (name.isEmpty()) {
            return "upload." + fallbackExtension;
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private static byte[] sha256(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static ApiException invalidImage(String field, String code) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_IMAGE,
                List.of(new ValidationIssue(field, code)));
    }

    private record DetectedFormat(String mediaType, String extension) {
    }

    public record ExifMetadata(boolean present, Instant capturedAt, Double latitude, Double longitude) {
    }

    public record ValidatedImage(
            byte[] content,
            String objectKey,
            String originalFilename,
            String mediaType,
            long byteSize,
            byte[] sha256Hash,
            int widthPx,
            int heightPx,
            ExifMetadata exif) {
    }
}
