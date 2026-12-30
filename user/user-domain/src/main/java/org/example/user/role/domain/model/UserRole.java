package org.example.user.role.domain.model;

import java.time.Instant;
import java.util.Objects;

public record UserRole(RoleEnum role, Instant grantedAt) {

    public UserRole {
        Objects.requireNonNull(role, "role must not be null");
        Objects.requireNonNull(grantedAt, "grantedAt must not be null");
    }
}
