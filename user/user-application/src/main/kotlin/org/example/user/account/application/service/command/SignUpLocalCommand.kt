package org.example.user.account.application.service.command

data class SignUpLocalCommand(
    val email: String,
    val nickname: String,
    val password: String,
)
