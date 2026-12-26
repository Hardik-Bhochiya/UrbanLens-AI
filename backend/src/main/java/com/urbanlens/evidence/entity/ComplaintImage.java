package com.urbanlens.evidence.entity;

import com.urbanlens.complaint.entity.Complaint;
import com.urbanlens.user.entity.UserAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "complaint_images")
public class ComplaintImage {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "complaint_id", nullable = false, updatable = false)
    private Complaint complaint;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploaded_by_user_id", nullable = false, updatable = false)
    private UserAccount uploadedBy;

    @Column(name = "bucket", nullable = false, updatable = false, length = 120)
    private String bucket;

    @Column(name = "object_key", nullable = false, updatable = false, length = 255)
    private String objectKey;

    @Column(name = "original_filename", nullable = false, updatable = false, length = 255)
    private String originalFilename;

    @Column(name = "media_type", nullable = false, updatable = false, length = 64)
    private String mediaType;

    @Column(name = "byte_size", nullable = false, updatable = false)
    private long byteSize;

    @Column(name = "sha256_hash", nullable = false, updatable = false, columnDefinition = "bytea")
    private byte[] sha256Hash;

    @Column(name = "width_px", nullable = false, updatable = false)
    private int widthPx;

    @Column(name = "height_px", nullable = false, updatable = false)
    private int heightPx;

    @Column(name = "exif_present", nullable = false, updatable = false)
    private boolean exifPresent;

    @Column(name = "exif_captured_at", updatable = false)
    private Instant exifCapturedAt;

    @Column(name = "exif_latitude", updatable = false)
    private Double exifLatitude;

    @Column(name = "exif_longitude", updatable = false)
    private Double exifLongitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 16)
    private ImageState state = ImageState.PENDING;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false)
    private Instant updatedAt;

    protected ComplaintImage() {
    }

    public ComplaintImage(
            Complaint complaint,
            UserAccount uploadedBy,
            String bucket,
            String objectKey,
            String originalFilename,
            String mediaType,
            long byteSize,
            byte[] sha256Hash,
            int widthPx,
            int heightPx,
            boolean exifPresent,
            Instant exifCapturedAt,
            Double exifLatitude,
            Double exifLongitude,
            ImageState state) {
        this.complaint = complaint;
        this.uploadedBy = uploadedBy;
        this.bucket = bucket;
        this.objectKey = objectKey;
        this.originalFilename = originalFilename;
        this.mediaType = mediaType;
        this.byteSize = byteSize;
        this.sha256Hash = sha256Hash;
        this.widthPx = widthPx;
        this.heightPx = heightPx;
        this.exifPresent = exifPresent;
        this.exifCapturedAt = exifCapturedAt;
        this.exifLatitude = exifLatitude;
        this.exifLongitude = exifLongitude;
        this.state = state;
    }

    public UUID getId() {
        return id;
    }

    public Complaint getComplaint() {
        return complaint;
    }

    public UserAccount getUploadedBy() {
        return uploadedBy;
    }

    public String getBucket() {
        return bucket;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getMediaType() {
        return mediaType;
    }

    public long getByteSize() {
        return byteSize;
    }

    public byte[] getSha256Hash() {
        return sha256Hash;
    }

    public int getWidthPx() {
        return widthPx;
    }

    public int getHeightPx() {
        return heightPx;
    }

    public boolean isExifPresent() {
        return exifPresent;
    }

    public Instant getExifCapturedAt() {
        return exifCapturedAt;
    }

    public Double getExifLatitude() {
        return exifLatitude;
    }

    public Double getExifLongitude() {
        return exifLongitude;
    }

    public ImageState getState() {
        return state;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void markAvailable() {
        this.state = ImageState.AVAILABLE;
    }

    public void markPurged() {
        this.state = ImageState.PURGED;
    }

    @PreUpdate
    void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }
}
