package org.example.oauth2.authorizationserver.token.adapter.out.vault.dto

@JvmRecord
data class SignResponse(
    val kid: String?,
    val alg: String?,
    val sigB64u: String?,
)
