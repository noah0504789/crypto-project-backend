package org.example.oauth2.authorizationserver.token.application.service.command

data class AuthorizedClientSaveCommand(
    val clientRegistrationId: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val claims: Map<String, String>,
)
