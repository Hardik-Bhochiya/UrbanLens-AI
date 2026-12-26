package com.urbanlens.evidence.repository;

import com.urbanlens.evidence.entity.ComplaintImage;
import com.urbanlens.evidence.entity.ImageState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ComplaintImageRepository extends JpaRepository<ComplaintImage, UUID> {
    long countByComplaintIdAndStateNot(UUID complaintId, ImageState excludedState);

    List<ComplaintImage> findByComplaintIdAndStateOrderByCreatedAtAscIdAsc(UUID complaintId, ImageState state);

    @EntityGraph(attributePaths = {"complaint", "complaint.municipality", "complaint.citizen", "uploadedBy"})
    Optional<ComplaintImage> findWithComplaintByIdAndState(UUID id, ImageState state);

    boolean existsBySha256HashAndState(byte[] sha256Hash, ImageState state);

    List<ComplaintImage> findByStateAndCreatedAtBefore(ImageState state, Instant cutoff);

    @Query("""
            SELECT i.id FROM ComplaintImage i
            WHERE i.complaint.id = :complaintId AND i.state = :state
            ORDER BY i.createdAt ASC, i.id ASC
            """)
    List<UUID> findIdsByComplaintIdAndState(@Param("complaintId") UUID complaintId, @Param("state") ImageState state);
}
