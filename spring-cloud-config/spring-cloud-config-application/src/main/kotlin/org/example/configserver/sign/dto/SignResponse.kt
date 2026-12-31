package org.example.configserver.sign.dto

@JvmRecord
data class SignResponse(
    val kid: String,
    val alg: String,
    val sigB64u: String,
)
