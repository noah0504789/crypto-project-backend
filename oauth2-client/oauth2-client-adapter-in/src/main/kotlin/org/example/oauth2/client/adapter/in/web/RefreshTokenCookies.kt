package org.example.oauth2.client.adapter.`in`.web

import jakarta.servlet.http.HttpServletRequest
import org.example.common.enums.AuthTokenKey
import org.example.common.properties.JwtProperties
import org.springframework.http.ResponseCookie
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class RefreshTokenCookies(private val jwtProperties: JwtProperties) {

    fun extractRefreshToken(request: HttpServletRequest?): String? = request?.cookies
        ?.firstOrNull { it.name == COOKIE_NAME && !it.value.isNullOrBlank() }
        ?.value

    fun getResponseCookie(refreshToken: String): ResponseCookie =
        refreshTokenCookie(refreshToken, Duration.ofMillis(jwtProperties.refreshTokenExpirationMs))

    fun deleteResponseCookie(refreshToken: String?): ResponseCookie =
        refreshTokenCookie(refreshToken.orEmpty(), Duration.ZERO)

    // 브라우저는 속성이 같은 쿠키만 지우므로 발급과 삭제가 같은 속성을 쓴다.
    private fun refreshTokenCookie(value: String, maxAge: Duration): ResponseCookie =
        ResponseCookie.from(COOKIE_NAME, value)
            .httpOnly(true)
            .secure(true)
            .sameSite("None")
            .maxAge(maxAge)
            .path("/")
            .build()

    private companion object {
        private val COOKIE_NAME = AuthTokenKey.REFRESH_TOKEN_COOKIE.value()
    }
}
