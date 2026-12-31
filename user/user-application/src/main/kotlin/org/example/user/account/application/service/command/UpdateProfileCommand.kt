package org.example.user.account.application.service.command

import java.util.UUID

data class UpdateProfileCommand(
    val publicId: UUID,
    val nickname: String,
)
