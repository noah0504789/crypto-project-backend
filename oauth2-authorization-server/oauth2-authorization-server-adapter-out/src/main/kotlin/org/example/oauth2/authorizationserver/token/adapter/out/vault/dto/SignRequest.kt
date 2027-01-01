package org.example.oauth2.authorizationserver.token.adapter.out.vault.dto

@JvmRecord
data class SignRequest(
    val keyName: String,
    val keyVersion: Int,
    val headerB64u: String,
    val payloadB64u: String,
)
