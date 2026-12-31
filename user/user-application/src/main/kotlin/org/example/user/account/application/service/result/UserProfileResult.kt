package org.example.user.account.application.service.result

import org.example.common.time.ServiceTimeConverter
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

/** 프로필 화면에 필요한 필드만 담는다. 권한은 싣지 않는다. */
data class UserProfileResult(
    val publicId: UUID,
    val nickname: String?,
    val email: String,
    val createdAt: LocalDateTime?,
) {

    fun createdAtInstant(): Instant? = ServiceTimeConverter.toInstant(createdAt)
}
