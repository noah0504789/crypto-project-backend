package org.example.apigateway.oauth2.validator

import org.example.common.enums.JwtClaimKey
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.Jwt

class RequiredUserIdClaimValidator : OAuth2TokenValidator<Jwt> {

    override fun validate(token: Jwt): OAuth2TokenValidatorResult {
        val userId: String? = token.getClaimAsString(JwtClaimKey.USER_ID.value())

        return if (userId.isNullOrBlank()) {
            OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", "Required claim 'id' is missing", null))
        } else {
            OAuth2TokenValidatorResult.success()
        }
    }
}
