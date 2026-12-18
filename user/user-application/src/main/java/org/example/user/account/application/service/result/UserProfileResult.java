package org.example.user.account.application.service.result;

import org.example.common.time.ServiceTimeConverter;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/** 프로필 화면에 필요한 필드만 담는다. 권한은 싣지 않는다. */
public record UserProfileResult(
        UUID publicId,
        String nickname,
        String email,
        LocalDateTime createdAt
) {

    public Instant createdAtInstant() {
        return ServiceTimeConverter.toInstant(createdAt);
    }
}
