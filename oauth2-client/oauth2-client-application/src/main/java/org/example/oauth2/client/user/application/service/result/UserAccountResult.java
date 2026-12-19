package org.example.oauth2.client.user.application.service.result;

import java.time.LocalDateTime;
import java.util.List;

public record UserAccountResult(
        String id,
        String sub,
        String nickname,
        String email,
        List<String> roles,
        LocalDateTime createdAt
) {
}
