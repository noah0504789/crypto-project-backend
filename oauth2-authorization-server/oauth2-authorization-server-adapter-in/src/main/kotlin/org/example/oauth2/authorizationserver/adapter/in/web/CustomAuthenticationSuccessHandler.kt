package org.example.oauth2.authorizationserver.adapter.`in`.web

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.example.oauth2.authorizationserver.token.application.policy.RefreshTokenPolicy
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.http.server.ServletServerHttpResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.OAuth2AccessToken
import org.springframework.security.oauth2.core.OAuth2RefreshToken
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient
import org.springframework.security.web.authentication.AuthenticationSuccessHandler
import org.springframework.stereotype.Component
import java.security.Principal
import java.time.temporal.ChronoUnit
import java.util.Base64

@Component
class CustomAuthenticationSuccessHandler(
    private val accessTokenResponseConverter: HttpMessageConverter<OAuth2AccessTokenResponse>,
    private val authorizationService: OAuth2AuthorizationService,
    @Qualifier("rotatingRefreshTokenPolicy") private val refreshTokenPolicy: RefreshTokenPolicy,
    private val objectMapper: ObjectMapper,
) : AuthenticationSuccessHandler {

    private val base64UrlDecoder = Base64.getUrlDecoder()

    override fun onAuthenticationSuccess(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authentication: Authentication,
    ) {
        val tokenAuthentication = castToAccessTokenAuthentication(authentication)
        val principal = castToAuthenticationPrincipal(tokenAuthentication.principal)
        val registeredClient = tokenAuthentication.registeredClient
        val accessToken = tokenAuthentication.accessToken
        val grantType: String? = request.getParameter(OAuth2ParameterNames.GRANT_TYPE)

        val refreshToken = refreshTokenPolicy.resolve(grantType, tokenAuthentication, principal, registeredClient)
        val claims = extractStringClaims(accessToken.tokenValue)

        if (refreshTokenPolicy.shouldSave(grantType, tokenAuthentication)) {
            authorizationService.save(buildRefreshTokenAuthorization(registeredClient, refreshToken, claims))
        }

        writeTokenResponse(response, accessToken, refreshToken)
    }

    private fun castToAccessTokenAuthentication(authentication: Authentication): OAuth2AccessTokenAuthenticationToken =
        authentication as? OAuth2AccessTokenAuthenticationToken
            ?: throw IllegalArgumentException("Unsupported authentication type: ${authentication.javaClass.name}")

    private fun castToAuthenticationPrincipal(principal: Any): Authentication =
        principal as? Authentication
            ?: throw IllegalArgumentException("Unsupported principal type: ${principal.javaClass.name}")

    private fun buildRefreshTokenAuthorization(
        registeredClient: RegisteredClient,
        refreshToken: OAuth2RefreshToken,
        claims: Map<String, String>,
    ): OAuth2Authorization {
        val principalName = resolvePrincipalName(claims)

        return OAuth2Authorization
            .withRegisteredClient(registeredClient)
            .authorizationGrantType(AuthorizationGrantType.TOKEN_EXCHANGE)
            .principalName(principalName)
            .attribute(Principal::class.java.name, UsernamePasswordAuthenticationToken(principalName, null))
            .refreshToken(refreshToken)
            .build()
    }

    private fun resolvePrincipalName(claims: Map<String, String>): String =
        claims["sub"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("JWT claim 'sub' is missing")

    private fun writeTokenResponse(
        response: HttpServletResponse,
        accessToken: OAuth2AccessToken,
        refreshToken: OAuth2RefreshToken,
    ) {
        val accessTokenResponse = OAuth2AccessTokenResponse.withToken(accessToken.tokenValue)
            .tokenType(accessToken.tokenType)
            .scopes(accessToken.scopes)
            .expiresIn(resolveExpiresIn(accessToken))
            .refreshToken(refreshToken.tokenValue)
            .build()

        accessTokenResponseConverter.write(accessTokenResponse, null, ServletServerHttpResponse(response))
    }

    private fun resolveExpiresIn(accessToken: OAuth2AccessToken): Long {
        val issuedAt = accessToken.issuedAt ?: return 0L
        val expiresAt = accessToken.expiresAt ?: return 0L

        return ChronoUnit.SECONDS.between(issuedAt, expiresAt)
    }

    private fun extractStringClaims(jwt: String): Map<String, String> {
        // 서명이 빈 토큰("a.b.")은 세 조각으로 세지 않는다.
        val parts = jwt.split('.').dropLastWhile { it.isEmpty() }
        require(parts.size == 3) { "Invalid JWT format" }

        val rawClaims = objectMapper.readValue(
            base64UrlDecoder.decode(parts[1]),
            object : TypeReference<Map<String, Any?>>() {},
        )

        return rawClaims.mapValues { it.value.toString() }
    }
}
