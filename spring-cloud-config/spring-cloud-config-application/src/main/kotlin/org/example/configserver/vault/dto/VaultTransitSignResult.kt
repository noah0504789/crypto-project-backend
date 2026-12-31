package org.example.configserver.vault.dto

@JvmRecord
data class VaultTransitSignResult(
    val signature: String,
    val keyVersion: String,
)
