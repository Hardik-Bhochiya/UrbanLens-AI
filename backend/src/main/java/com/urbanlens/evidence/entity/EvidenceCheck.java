package com.urbanlens.evidence.entity;

import com.urbanlens.complaint.entity.Complaint;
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
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "evidence_checks")
public class EvidenceCheck {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "complaint_id", nullable = false, updatable = false)
    private Complaint complaint;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "complaint_image_id", updatable = false)
    private ComplaintImage image;

    @Column(name = "check_key", nullable = false, updatable = false)
    private UUID checkKey;

    @Column(name = "check_type", nullable = false, updatable = false, length = 64)
    private String checkType;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, updatable = false, length = 16)
    private EvidenceOutcome outcome;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", updatable = false, length = 64)
    private EvidenceReasonCode reasonCode;

    @Column(name = "details", updatable = false, length = 300)
    private String details;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected EvidenceCheck() {
    }

    public EvidenceCheck(Complaint complaint, ComplaintImage image, UUID checkKey, String checkType,
            EvidenceOutcome outcome, EvidenceReasonCode reasonCode, String details) {
        this.complaint = complaint;
        this.image = image;
        this.checkKey = checkKey;
        this.checkType = checkType;
        this.outcome = outcome;
        this.reasonCode = reasonCode;
        this.details = details;
    }

    public UUID getId() {
        return id;
    }

    public Complaint getComplaint() {
        return complaint;
    }

    public ComplaintImage getImage() {
        return image;
    }

    public UUID getCheckKey() {
        return checkKey;
    }

    public String getCheckType() {
        return checkType;
    }

    public EvidenceOutcome getOutcome() {
        return outcome;
    }

    public EvidenceReasonCode getReasonCode() {
        return reasonCode;
    }

    public String getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
