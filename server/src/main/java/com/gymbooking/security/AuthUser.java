package com.gymbooking.security;

import java.util.Set;

public record AuthUser(
        Long userId,
        String nickname,
        Set<String> roles,
        Long memberProfileId,
        Long coachProfileId
) {
    public boolean hasRole(String roleCode) {
        return roles != null && roles.contains(roleCode);
    }
}
