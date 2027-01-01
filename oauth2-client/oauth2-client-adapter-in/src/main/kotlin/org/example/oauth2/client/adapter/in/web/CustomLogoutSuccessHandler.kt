package org.example.oauth2.client.adapter.`in`.web

import com.nimbusds.jwt.SignedJWT
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.example.common.enums.AuthTokenKey
import org.example.oauth2.client.properties.InternalAuthServerProperties
import org.example.oauth2.client.token.application.port.`in`.BlacklistTokenUseCase
import org.example.oauth2.client.token.application.port.`in`.RefreshTokenUseCase
import org.springframework.http.HttpHeaders
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtValidationException
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler
import org.springframework.stereotype.Component
import java.text.ParseException

@Component
class CustomLogoutSuccessHandler(
    private val authorizedClientService: OAuth2AuthorizedClientService,
    private val refreshTokenUseCase: RefreshTokenUseCase,
    private val refreshTokenCookies: RefreshTokenCookies,
    private val blacklistTokenService: BlacklistTokenUseCase,
    private val authServerJwtDecoder: JwtDecoder,
    private val internalAuthServerProperties: InternalAuthServerProperties,
) : LogoutSuccessHandler {

    override fun onLogoutSuccess(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authentication: Authentication?,
    ) {
        val accessToken = extractBearerToken(request) ?: return writeUnauthorized(response)
        val email = try {
            resolveSubject(accessToken)
        } catch (e: RuntimeException) {
            return writeUnauthorized(response)
        }

        blacklistTokenService.register(accessToken)

        val clientRegistrationId = internalAuthServerProperties.clientRegistrationId
        val refreshToken = refreshTokenUseCase.findValue(clientRegistrationId, email)
        val refreshTokenDeleteCookie = refreshTokenCookies.deleteResponseCookie(refreshToken)

        authorizedClientService.removeAuthorizedClient(clientRegistrationId, email)

        response.setHeader(HttpHeaders.SET_COOKIE, refreshTokenDeleteCookie.toString())
        response.status = HttpServletResponse.SC_OK
        response.writer.write(LOGOUT_SUCCESS_MESSAGE)
    }

    private fun extractBearerToken(request: HttpServletRequest): String? {
        val prefix = AuthTokenKey.BEARER_PREFIX.value()

        return request.getHeader(HttpHeaders.AUTHORIZATION)
            ?.takeIf { it.startsWith(prefix) }
            ?.removePrefix(prefix)
            ?.takeIf { it.isNotBlank() }
    }

    private fun resolveSubject(accessToken: String): String =
        try {
            requireSubject(authServerJwtDecoder.decode(accessToken).subject)
        } catch (e: JwtValidationException) {
            parseSubjectWithoutValidation(accessToken)
        }

    private fun parseSubjectWithoutValidation(accessToken: String): String =
        try {
            requireSubject(SignedJWT.parse(accessToken).jwtClaimsSet.subject)
        } catch (e: ParseException) {
            throw IllegalArgumentException("Invalid JWT", e)
        }

    private fun requireSubject(subject: String?): String {
        require(!subject.isNullOrBlank()) { "JWT subject is missing" }

        return subject
    }

    private fun writeUnauthorized(response: HttpServletResponse) {
        response.status = HttpServletResponse.SC_UNAUTHORIZED
        response.writer.write(INVALID_TOKEN_MESSAGE)
    }

    private companion object {
        private const val INVALID_TOKEN_MESSAGE = "invalid token"
        private const val LOGOUT_SUCCESS_MESSAGE = "logout success!"
    }
}
