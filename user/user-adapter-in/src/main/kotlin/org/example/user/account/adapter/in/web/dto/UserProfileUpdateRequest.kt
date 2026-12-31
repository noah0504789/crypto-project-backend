package org.example.user.account.adapter.`in`.web.dto

import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.example.common.validation.NotBlankIfPresent
import org.example.user.account.application.service.command.UpdateProfileCommand
import org.example.user.account.application.validation.UniqueUserNickname
import java.util.UUID

@JvmRecord
data class UserProfileUpdateRequest(
    @field:UniqueUserNickname
    @field:NotBlankIfPresent
    @field:Size(min = 2, max = 20, message = "{user.profile.nickname.size}")
    @field:Pattern(regexp = "^[가-힣a-zA-Z0-9_]+$", message = "{user.profile.nickname.pattern}")
    val nickname: String?,
) {

    fun isEmpty(): Boolean = nickname == null

    fun toCommand(publicId: UUID): UpdateProfileCommand = UpdateProfileCommand(publicId, nickname!!)
}
