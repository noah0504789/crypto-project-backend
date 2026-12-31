package org.example.apigateway.config

import org.example.apigateway.oauth2.validator.BlacklistAwareReactiveJwtDecoder
import org.example.apigateway.oauth2.validator.ReactiveBlacklistTokenValidator
import org.example.apigateway.oauth2.validator.RequiredUserIdClaimValidator
import org.example.common.properties.JwtProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder

@Configuration
class ReactiveJwtDecoderConfig(private val blacklistTokenValidator: ReactiveBlacklistTokenValidator) {

    @Bean
    fun reactiveJwtDecoder(jwtProperties: JwtProperties): ReactiveJwtDecoder {
        val jwtDecoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwtProperties.jwksUri).build()
        jwtDecoder.setJwtValidator(jwtValidator(jwtProperties))

        return BlacklistAwareReactiveJwtDecoder(jwtDecoder, blacklistTokenValidator)
    }

    private fun jwtValidator(jwtProperties: JwtProperties): OAuth2TokenValidator<Jwt> =
        DelegatingOAuth2TokenValidator(
            JwtValidators.createDefaultWithIssuer(jwtProperties.issuerUri),
            RequiredUserIdClaimValidator(),
        )
}
