package com.urbanlens.complaint.service;

import com.urbanlens.complaint.entity.ComplaintSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

public final class ComplaintFingerprint {
    private ComplaintFingerprint() {
    }

    public static byte[] forDirectSubmission(UUID municipalityId, UUID categoryId, String title, String description,
            double latitude, double longitude, String address, ComplaintSource source) {
        String canonical = String.join("\n",
                "DIRECT",
                municipalityId.toString(),
                categoryId.toString(),
                title,
                description,
                formatCoord(latitude),
                formatCoord(longitude),
                address == null ? "" : address,
                source.name());
        return sha256(canonical);
    }

    public static byte[] forDraftSubmission(UUID draftId, UUID municipalityId, UUID categoryId, String title,
            String description, double latitude, double longitude, String address) {
        String canonical = String.join("\n",
                "DRAFT",
                draftId.toString(),
                municipalityId.toString(),
                categoryId.toString(),
                title,
                description,
                formatCoord(latitude),
                formatCoord(longitude),
                address == null ? "" : address);
        return sha256(canonical);
    }

    private static String formatCoord(double value) {
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).toPlainString();
    }

    private static byte[] sha256(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
