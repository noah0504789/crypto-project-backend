package org.example.oauth2.client.user.application.service.command;

public record UserSignInCommand(
        String providerSub,
        String email,
        String nickname
) {
}
