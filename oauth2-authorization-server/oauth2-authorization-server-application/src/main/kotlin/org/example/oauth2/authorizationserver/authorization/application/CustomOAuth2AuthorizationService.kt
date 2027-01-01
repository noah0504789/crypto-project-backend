package org.example.oauth2.authorizationserver.authorization.application

import org.example.oauth2.authorizationserver.token.application.port.out.AccessTokenPort
import org.example.oauth2.authorizationserver.token.application.port.out.RefreshTokenPort
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.OAuth2AccessToken
import org.springframework.security.oauth2.core.OAuth2RefreshToken
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat
import org.springframework.stereotype.Service
import java.security.Principal
import java.time.Instant

@Service
class CustomOAuth2AuthorizationService(
    private val accessTokenPort: AccessTokenPort,
    private val refreshTokenPort: RefreshTokenPort,
    private val registeredClientRepository: RegisteredClientRepository,
    private val oAuth2RegisteredClientProperties: OAuth2RegisteredClientProperties,
) : OAuth2AuthorizationService {

    override fun save(authorization: OAuth2Authorization) {
        val refreshToken = authorization.refreshToken?.token ?: return

        refreshTokenPort.cache(
            refreshToken.tokenValue,
            oAuth2RegisteredClientProperties.registrationId,
            authorization.principalName,
        )
    }

    override fun remove(authorization: OAuth2Authorization) {
        // no-op
    }

    override fun findById(id: String): OAuth2Authorization? = null // no-use

    override fun findByToken(token: String?, tokenType: OAuth2TokenType?): OAuth2Authorization? {
        require(!token.isNullOrBlank()) { "token cannot be empty" }

        return when {
            tokenType == OAuth2TokenType.ACCESS_TOKEN && accessTokenPort.existsByToken(token) ->
                getAccessOAuth2Authorization(token)

            tokenType == OAuth2TokenType.REFRESH_TOKEN &&
                refreshTokenPort.existsByToken(oAuth2RegisteredClientProperties.registrationId, token) ->
                getRefreshOAuth2Authorization(token)

            else -> null
        }
    }

    private fun getAccessOAuth2Authorization(token: String): OAuth2Authorization? {
        val claims = accessTokenPort.findClaims(token)
        if (claims.isEmpty()) {
            return null
        }

        val registeredClient = registeredClientRepository.findById(oAuth2RegisteredClientProperties.id) ?: return null
        val principalName = resolvePrincipalName(claims)

        val accessToken = OAuth2AccessToken(
            OAuth2AccessToken.TokenType.BEARER,
            token,
            parseInstant(claims["iat"]),
            parseInstant(claims["exp"]),
        )

        return OAuth2Authorization
            .withRegisteredClient(registeredClient)
            .authorizationGrantType(AuthorizationGrantType.TOKEN_EXCHANGE)
            .principalName(principalName)
            .attribute(Principal::class.java.name, UsernamePasswordAuthenticationToken(principalName, null))
            .token(accessToken) { metadata ->
                metadata[OAuth2TokenFormat::class.java.name] = OAuth2TokenFormat.SELF_CONTAINED.value
                metadata[OAuth2Authorization.Token.CLAIMS_METADATA_NAME] = HashMap(claims)
            }
            .build()
    }

    private fun getRefreshOAuth2Authorization(token: String): OAuth2Authorization? {
        val email = refreshTokenPort.findEmail(oAuth2RegisteredClientProperties.registrationId, token)
        if (email.isNullOrBlank()) {
            return null
        }

        val registeredClient = registeredClientRepository.findById(oAuth2RegisteredClientProperties.id) ?: return null

        return OAuth2Authorization
            .withRegisteredClient(registeredClient)
            .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
            .principalName(email)
            .attribute(Principal::class.java.name, UsernamePasswordAuthenticationToken(email, null))
            .token(OAuth2RefreshToken(token, null))
            .build()
    }

    private fun resolvePrincipalName(claims: Map<String, String>): String =
        claims["email"]?.takeIf { it.isNotBlank() }
            ?: claims["sub"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("JWT claims must contain email or sub")

    private fun parseInstant(value: String?): Instant? =
        when {
            value.isNullOrBlank() -> null
            value.matches(EPOCH_SECOND) -> Instant.ofEpochSecond(value.toLong())
            else -> Instant.parse(value)
        }

    private companion object {
        val EPOCH_SECOND = Regex("\\d+")
    }
}
