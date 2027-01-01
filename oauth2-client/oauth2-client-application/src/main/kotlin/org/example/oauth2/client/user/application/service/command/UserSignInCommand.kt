package org.example.oauth2.client.user.application.service.command

@JvmRecord
data class UserSignInCommand(
    val providerSub: String,
    val email: String,
    val nickname: String,
)
