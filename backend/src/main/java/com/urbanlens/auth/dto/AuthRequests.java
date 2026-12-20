package com.urbanlens.auth.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class AuthRequests {
    private static final String MUNICIPALITY_CODE = "^[a-z0-9][a-z0-9_-]{0,62}$";

    private AuthRequests() {
    }

    public record Register(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 160) String displayName,
            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotNull @Size(min = 12, max = 72) String password,
            @NotBlank @Pattern(regexp = MUNICIPALITY_CODE) String municipalityCode) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected registration field");
        }

        @Override
        public String toString() {
            return "Register[redacted]";
        }
    }

    public record Login(
            @NotBlank @Email @Size(max = 254) String email,
            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotNull @Size(min = 1, max = 72) String password,
            @NotBlank @Pattern(regexp = MUNICIPALITY_CODE) String municipalityCode) {
        @Override
        public String toString() {
            return "Login[redacted]";
        }
    }

    public record Refresh(
            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotNull @Size(min = 1, max = 128)
            String refreshToken) {
        @Override
        public String toString() {
            return "Refresh[redacted]";
        }
    }

    public record CreateOfficer(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 160) String displayName,
            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotNull @Size(min = 12, max = 72) String password,
            @NotNull UUID departmentId) {

        @JsonAnySetter
        void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Unexpected officer creation field");
        }

        @Override
        public String toString() {
            return "CreateOfficer[redacted]";
        }
    }

    public record ChangeStatus(@NotNull ManagedStatus status) {
    }

    public enum ManagedStatus {
        ACTIVE, DISABLED
    }
}
