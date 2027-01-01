package org.example.oauth2.client.user.application.service.result

import java.time.LocalDateTime

@JvmRecord
data class UserAccountResult(
    val id: String,
    val sub: String,
    val nickname: String,
    val email: String,
    val roles: List<String>,
    val createdAt: LocalDateTime?,
)
