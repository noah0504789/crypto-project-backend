package org.example.oauth2.client.user.port.out

import org.example.oauth2.client.user.application.service.result.UserAccountResult
import java.util.Optional

interface UserPort {

    fun findByEmail(email: String): Optional<UserAccountResult>

    fun signUpOauth2(sub: String, email: String, nickname: String): UserAccountResult
}
