package com.urbanlens.complaint.repository;

import com.urbanlens.complaint.entity.ComplaintStatusHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ComplaintStatusHistoryJpaRepository extends JpaRepository<ComplaintStatusHistory, UUID> {
    List<ComplaintStatusHistory> findByComplaintIdOrderBySequenceNoAsc(UUID complaintId);

    @Query("SELECT COALESCE(MAX(h.sequenceNo), -1) FROM ComplaintStatusHistory h WHERE h.complaint.id = :complaintId")
    long findMaxSequenceNoByComplaintId(@Param("complaintId") UUID complaintId);
}
