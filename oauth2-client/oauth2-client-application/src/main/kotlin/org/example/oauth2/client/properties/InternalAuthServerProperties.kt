package org.example.oauth2.client.properties

import org.springframework.boot.context.properties.ConfigurationProperties

@JvmRecord
@ConfigurationProperties(prefix = "oauth2.internal-auth-server")
data class InternalAuthServerProperties(val clientRegistrationId: String)
