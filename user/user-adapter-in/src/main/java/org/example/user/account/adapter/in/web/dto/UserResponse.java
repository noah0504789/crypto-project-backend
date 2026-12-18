package org.example.user.account.adapter.in.web.dto;

import org.example.user.account.application.service.result.UserProfileResult;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String nickname,
        String email,
        Instant createdAt
) {
    public static UserResponse from(UserProfileResult profile) {
        return new UserResponse(
                profile.publicId(),
                profile.nickname(),
                profile.email(),
                profile.createdAtInstant()
        );
    }
}
