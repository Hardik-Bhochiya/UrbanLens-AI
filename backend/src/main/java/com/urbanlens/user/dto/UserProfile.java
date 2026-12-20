package com.urbanlens.user.dto;

import com.urbanlens.security.Role;
import java.util.Set;
import java.util.UUID;

public record UserProfile(UUID id, String email, String displayName, UUID municipalityId, String municipalityCode,
                          Set<Role> roles, Set<UUID> departmentIds) {
}
