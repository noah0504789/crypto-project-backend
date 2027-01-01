package org.example.oauth2.authorizationserver.adapter.`in`.config

import org.example.common.enums.JwtClaimKey
import org.example.oauth2.authorizationserver.user.application.port.`in`.UserQueryUseCase
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator
import org.springframework.security.oauth2.server.authorization.token.OAuth2RefreshTokenGenerator
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator

@Configuration
class TokenConfig {

    @Bean
    fun tokenGenerator(
        @Qualifier("rs256JwtEncoder") rs256JwtEncoder: JwtEncoder,
        customizers: ObjectProvider<OAuth2TokenCustomizer<JwtEncodingContext>>,
    ): OAuth2TokenGenerator<*> {
        val jwtGenerator = JwtGenerator(rs256JwtEncoder)
        jwtGenerator.setJwtCustomizer { context ->
            customizers.orderedStream().forEach { it.customize(context) }
        }

        return DelegatingOAuth2TokenGenerator(
            jwtGenerator,
            OAuth2AccessTokenGenerator(),
            OAuth2RefreshTokenGenerator(),
        )
    }

    @Bean
    fun jwtCustomizer(userQueryUseCase: UserQueryUseCase): OAuth2TokenCustomizer<JwtEncodingContext> =
        OAuth2TokenCustomizer { context ->
            if (context.tokenType != OAuth2TokenType.ACCESS_TOKEN) {
                return@OAuth2TokenCustomizer
            }

            val principal: Authentication? = context.getPrincipal()
            val name = principal?.name ?: return@OAuth2TokenCustomizer

            userQueryUseCase.findByEmail(name).ifPresent { user ->
                context.claims
                    .claim(JwtClaimKey.ROLES.value(), user.roles)
                    .claim(JwtClaimKey.USER_ID.value(), user.id)
            }
        }
}
