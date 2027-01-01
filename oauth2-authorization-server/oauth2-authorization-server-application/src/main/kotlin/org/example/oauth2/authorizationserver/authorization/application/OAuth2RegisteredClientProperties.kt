package org.example.oauth2.authorizationserver.authorization.application

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "oauth2.registered-client")
data class OAuth2RegisteredClientProperties(
    val id: String,
    val registrationId: String,
    val secret: String,
)
