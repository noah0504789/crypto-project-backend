package org.example.oauth2.authorizationserver.user.application.service.result

data class UserAuthorityResult(
    val id: String,
    val roles: List<String>,
)
