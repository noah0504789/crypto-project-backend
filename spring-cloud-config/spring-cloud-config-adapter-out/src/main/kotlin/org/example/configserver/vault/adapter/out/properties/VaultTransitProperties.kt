package org.example.configserver.vault.adapter.out.properties

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "vault.transit")
data class VaultTransitProperties(
    val signPathPrefix: String,
    val keyPathPrefix: String,
)
