package com.urbanlens.complaint.entity;

import com.urbanlens.category.entity.Category;
import com.urbanlens.location.entity.LocationSource;
import com.urbanlens.municipality.entity.MunicipalArea;
import com.urbanlens.municipality.entity.Municipality;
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
@Table(name = "complaints")
public class Complaint {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "reference_number", unique = true, length = 32)
    private String referenceNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "municipality_id", nullable = false, updatable = false)
    private Municipality municipality;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "citizen_id", nullable = false, updatable = false)
    private UserAccount citizen;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "municipal_area_id")
    private MunicipalArea municipalArea;

    @Column(name = "incident_id")
    private UUID incidentId;

    @Column(name = "title", length = 160)
    private String title;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(name = "location_accuracy_meters")
    private Double locationAccuracyMeters;

    @Enumerated(EnumType.STRING)
    @Column(name = "location_source", nullable = false, length = 24)
    private LocationSource locationSource = LocationSource.MANUAL_PIN;

    @Column(name = "out_of_area", nullable = false)
    private boolean outOfArea;

    @Column(name = "needs_location_review", nullable = false)
    private boolean needsLocationReview;

    @Column(name = "address", length = 300)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private ComplaintSource source = ComplaintSource.MANUAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private ComplaintStatus status = ComplaintStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 16)
    private ComplaintPriority priority = ComplaintPriority.NORMAL;

    @Column(name = "idempotency_key")
    private UUID idempotencyKey;

    @Column(name = "request_fingerprint", columnDefinition = "bytea")
    private byte[] requestFingerprint;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false)
    private Instant updatedAt;

    protected Complaint() {
    }

    public static Complaint newDraft(Municipality municipality, UserAccount citizen, Category category,
            String title, String description, String address, ComplaintSource source) {
        var complaint = new Complaint();
        complaint.municipality = municipality;
        complaint.citizen = citizen;
        complaint.category = category;
        complaint.title = title;
        complaint.description = description;
        complaint.address = address;
        complaint.source = source == null ? ComplaintSource.MANUAL : source;
        complaint.status = ComplaintStatus.DRAFT;
        complaint.priority = ComplaintPriority.NORMAL;
        return complaint;
    }

    public void updateDraft(Category category, String title, String description, String address) {
        this.category = category;
        this.title = title;
        this.description = description;
        this.address = address;
    }

    public void setMunicipalArea(MunicipalArea municipalArea) {
        this.municipalArea = municipalArea;
    }

    public UUID getId() {
        return id;
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public Municipality getMunicipality() {
        return municipality;
    }

    public UserAccount getCitizen() {
        return citizen;
    }

    public Category getCategory() {
        return category;
    }

    public MunicipalArea getMunicipalArea() {
        return municipalArea;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public Double getLocationAccuracyMeters() {
        return locationAccuracyMeters;
    }

    public LocationSource getLocationSource() {
        return locationSource;
    }

    public boolean isOutOfArea() {
        return outOfArea;
    }

    public boolean isNeedsLocationReview() {
        return needsLocationReview;
    }

    public String getAddress() {
        return address;
    }

    public ComplaintSource getSource() {
        return source;
    }

    public ComplaintStatus getStatus() {
        return status;
    }

    public ComplaintPriority getPriority() {
        return priority;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public byte[] getRequestFingerprint() {
        return requestFingerprint;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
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

    @PreUpdate
    void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }
}
