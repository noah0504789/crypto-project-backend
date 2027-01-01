package org.example.oauth2.authorizationserver.adapter.`in`.config

import org.example.common.properties.JwtProperties
import org.example.oauth2.authorizationserver.authorization.application.OAuth2RegisteredClientProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.ClientAuthenticationMethod
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings
import java.time.Duration

@Configuration
class AuthorizationServerConfig(
    private val jwtProperties: JwtProperties,
    private val oAuth2RegisteredClientProperties: OAuth2RegisteredClientProperties,
    private val passwordEncoder: PasswordEncoder,
) {

    @Bean
    fun authorizationServerSettings(): AuthorizationServerSettings =
        AuthorizationServerSettings.builder()
            .issuer(jwtProperties.issuerUri())
            .build()

    @Bean
    fun registeredClientRepository(): RegisteredClientRepository =
        InMemoryRegisteredClientRepository(registeredClient())

    @Bean
    fun accessTokenResponseConverter(): HttpMessageConverter<OAuth2AccessTokenResponse> =
        OAuth2AccessTokenResponseHttpMessageConverter()

    private fun registeredClient(): RegisteredClient =
        RegisteredClient.withId(oAuth2RegisteredClientProperties.id)
            .clientId(oAuth2RegisteredClientProperties.id)
            .clientSecret(passwordEncoder.encode(oAuth2RegisteredClientProperties.secret))
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .authorizationGrantType(AuthorizationGrantType.TOKEN_EXCHANGE)
            .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
            .clientSettings(
                ClientSettings.builder()
                    .requireAuthorizationConsent(false)
                    .build(),
            )
            .tokenSettings(
                TokenSettings.builder()
                    .accessTokenTimeToLive(Duration.ofMillis(jwtProperties.accessTokenExpirationMs()))
                    .refreshTokenTimeToLive(Duration.ofMillis(jwtProperties.refreshTokenExpirationMs()))
                    .accessTokenFormat(OAuth2TokenFormat.SELF_CONTAINED)
                    .reuseRefreshTokens(false)
                    .build(),
            )
            .build()
}
