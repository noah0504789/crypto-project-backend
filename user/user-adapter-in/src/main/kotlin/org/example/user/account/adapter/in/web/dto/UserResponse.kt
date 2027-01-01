package org.example.user.account.adapter.`in`.web.dto

import org.example.user.account.application.service.result.UserProfileResult
import java.time.Instant
import java.util.UUID

@JvmRecord
data class UserResponse(
    val id: UUID,
    val nickname: String?,
    val email: String,
    val createdAt: Instant?,
) {

    companion object {

        fun from(profile: UserProfileResult): UserResponse =
            UserResponse(profile.publicId, profile.nickname, profile.email, profile.createdAtInstant())
    }
}
