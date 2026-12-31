package org.example.configserver.vault.adapter.out.dto

@JvmRecord
data class VaultSignRequest(
    val input: String,
    val prehashed: Boolean,
    val hash_algorithm: String,
    val signature_algorithm: String,
    val key_version: Int?,
)
