package org.example.user.account.adapter.`in`.web.dto

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.example.user.account.application.service.command.SignUpLocalCommand
import org.example.user.account.application.validation.UniqueUserNickname

// 빠진 필드는 null 로 받아 @NotBlank 가 필드별 오류로 응답하게 한다.
@JvmRecord
data class UserCreateRequest(
    @field:NotBlank(message = "{user.create.email.not-blank}")
    @field:Email(message = "{user.create.email.format}")
    val email: String?,

    @field:UniqueUserNickname
    @field:NotBlank(message = "{user.create.nickname.not-blank}")
    @field:Size(min = 2, max = 20, message = "{user.create.nickname.size}")
    @field:Pattern(regexp = "^[가-힣a-zA-Z0-9_]+$", message = "{user.create.nickname.pattern}")
    val nickname: String?,

    @field:NotBlank(message = "{user.create.password.not-blank}")
    @field:Size(min = 8, max = 60, message = "{user.create.password.size}")
    val password: String?,
) {

    fun toCommand(): SignUpLocalCommand = SignUpLocalCommand(email!!, nickname!!, password!!)
}
