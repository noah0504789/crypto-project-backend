package org.example.configserver.sign.dto

@JvmRecord
data class SignRequest(
    val keyName: String,
    val keyVersion: Int?,
    val headerB64u: String,
    val payloadB64u: String,
)
