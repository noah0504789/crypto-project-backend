package org.example.oauth2.client.adapter.`in`.web

import jakarta.servlet.http.HttpServletRequest
import org.example.common.enums.AuthTokenKey
import org.example.oauth2.client.token.application.port.`in`.RefreshTokenUseCase
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class AuthController(
    private val refreshTokenUseCase: RefreshTokenUseCase,
    private val refreshTokenCookies: RefreshTokenCookies,
) {

    @PostMapping("\${api-path.auth.refresh}")
    fun myAuthRefresh(request: HttpServletRequest): ResponseEntity<String> {
        val refreshToken = refreshTokenCookies.extractRefreshToken(request)
        if (refreshToken == null) {
            log.warn("[auth] refresh token missing")
            return unauthorized("Refresh Token not exists")
        }

        val tokens = try {
            refreshTokenUseCase.reissue(refreshToken)
        } catch (e: Exception) {
            log.warn("[auth] Token reissue failed: {}", e.message)
            return unauthorized("invalid token")
        }
        val newRefreshToken = tokens.refreshToken ?: return unauthorized("Refresh Token not issued")

        return ResponseEntity.status(HttpStatus.CREATED)
            .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Location, Authorization")
            .header(HttpHeaders.AUTHORIZATION, AuthTokenKey.BEARER_PREFIX.value() + tokens.accessToken)
            .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.getResponseCookie(newRefreshToken).toString())
            .body("Access Token/Refresh Token Issue Success")
    }

    private fun unauthorized(message: String): ResponseEntity<String> =
        ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Location, Authorization")
            .header(HttpHeaders.LOCATION, "/login")
            .body(message)

    private companion object {
        private val log = LoggerFactory.getLogger(AuthController::class.java)
    }
}
