package org.example.configserver.vault.dto

data class VaultTransitSignResult(
    val signature: String,
    val keyVersion: String,
)
