package org.example.user.account.application.service.command

data class SignUpOauth2Command(
    val sub: String,
    val email: String,
    val nickname: String,
)
