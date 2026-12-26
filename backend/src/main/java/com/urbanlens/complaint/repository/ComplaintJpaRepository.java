package com.urbanlens.complaint.repository;

import com.urbanlens.complaint.entity.Complaint;
import com.urbanlens.complaint.entity.ComplaintStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ComplaintJpaRepository extends JpaRepository<Complaint, UUID> {
    @Query(value = "SELECT nextval('complaint_reference_seq')", nativeQuery = true)
    long nextReferenceSequence();

    @EntityGraph(attributePaths = {"category", "municipalArea"})
    Optional<Complaint> findByIdAndCitizenIdAndMunicipalityId(UUID id, UUID citizenId, UUID municipalityId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT c FROM Complaint c
            WHERE c.id = :id AND c.citizen.id = :citizenId AND c.municipality.id = :municipalityId
            """)
    Optional<Complaint> findOwnedForUpdate(@Param("id") UUID id, @Param("citizenId") UUID citizenId,
            @Param("municipalityId") UUID municipalityId);

    @EntityGraph(attributePaths = {"category", "municipalArea"})
    Optional<Complaint> findByCitizenIdAndIdempotencyKey(UUID citizenId, UUID idempotencyKey);

    @EntityGraph(attributePaths = {"category", "municipalArea"})
    Page<Complaint> findByCitizenIdAndMunicipalityId(UUID citizenId, UUID municipalityId, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "municipalArea"})
    Page<Complaint> findByCitizenIdAndMunicipalityIdAndStatus(UUID citizenId, UUID municipalityId,
            ComplaintStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "municipalArea"})
    Page<Complaint> findByCitizenIdAndMunicipalityIdAndCategoryId(UUID citizenId, UUID municipalityId,
            UUID categoryId, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "municipalArea"})
    Page<Complaint> findByCitizenIdAndMunicipalityIdAndStatusAndCategoryId(UUID citizenId, UUID municipalityId,
            ComplaintStatus status, UUID categoryId, Pageable pageable);

    @Query(value = """
            INSERT INTO complaints (
                reference_number, municipality_id, citizen_id, category_id, municipal_area_id,
                title, description, latitude, longitude, location,
                location_accuracy_meters, location_source, out_of_area, needs_location_review, address,
                source, status, priority, idempotency_key, request_fingerprint, submitted_at
            ) VALUES (
                :referenceNumber, :municipalityId, :citizenId, :categoryId, :wardId,
                :title, :description, :latitude, :longitude,
                ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                :accuracyMeters, :locationSource, :outOfArea, :needsLocationReview,
                :address, :source, 'SUBMITTED', 'NORMAL', :idempotencyKey, :fingerprint, :submittedAt
            )
            RETURNING id
            """, nativeQuery = true)
    UUID insertSubmitted(
            @Param("referenceNumber") String referenceNumber,
            @Param("municipalityId") UUID municipalityId,
            @Param("citizenId") UUID citizenId,
            @Param("categoryId") UUID categoryId,
            @Param("wardId") UUID wardId,
            @Param("title") String title,
            @Param("description") String description,
            @Param("latitude") double latitude,
            @Param("longitude") double longitude,
            @Param("accuracyMeters") Double accuracyMeters,
            @Param("locationSource") String locationSource,
            @Param("outOfArea") boolean outOfArea,
            @Param("needsLocationReview") boolean needsLocationReview,
            @Param("address") String address,
            @Param("source") String source,
            @Param("idempotencyKey") UUID idempotencyKey,
            @Param("fingerprint") byte[] fingerprint,
            @Param("submittedAt") Instant submittedAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE complaints
            SET latitude = :latitude,
                longitude = :longitude,
                location = ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                municipal_area_id = :wardId,
                location_accuracy_meters = :accuracyMeters,
                location_source = :locationSource,
                out_of_area = :outOfArea,
                needs_location_review = :needsLocationReview,
                updated_at = CURRENT_TIMESTAMP,
                version = version + 1
            WHERE id = :id AND citizen_id = :citizenId AND municipality_id = :municipalityId AND status = 'DRAFT'
            """, nativeQuery = true)
    int updateDraftLocation(
            @Param("id") UUID id,
            @Param("citizenId") UUID citizenId,
            @Param("municipalityId") UUID municipalityId,
            @Param("latitude") double latitude,
            @Param("longitude") double longitude,
            @Param("wardId") UUID wardId,
            @Param("accuracyMeters") Double accuracyMeters,
            @Param("locationSource") String locationSource,
            @Param("outOfArea") boolean outOfArea,
            @Param("needsLocationReview") boolean needsLocationReview);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE complaints
            SET reference_number = :referenceNumber,
                municipal_area_id = :wardId,
                location = ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
                out_of_area = :outOfArea,
                needs_location_review = :needsLocationReview,
                status = 'SUBMITTED',
                priority = 'NORMAL',
                idempotency_key = :idempotencyKey,
                request_fingerprint = :fingerprint,
                submitted_at = :submittedAt,
                updated_at = CURRENT_TIMESTAMP,
                version = version + 1
            WHERE id = :id
              AND citizen_id = :citizenId
              AND municipality_id = :municipalityId
              AND status = 'DRAFT'
            """, nativeQuery = true)
    int markDraftSubmitted(
            @Param("id") UUID id,
            @Param("citizenId") UUID citizenId,
            @Param("municipalityId") UUID municipalityId,
            @Param("referenceNumber") String referenceNumber,
            @Param("wardId") UUID wardId,
            @Param("latitude") double latitude,
            @Param("longitude") double longitude,
            @Param("outOfArea") boolean outOfArea,
            @Param("needsLocationReview") boolean needsLocationReview,
            @Param("idempotencyKey") UUID idempotencyKey,
            @Param("fingerprint") byte[] fingerprint,
            @Param("submittedAt") Instant submittedAt);
}
