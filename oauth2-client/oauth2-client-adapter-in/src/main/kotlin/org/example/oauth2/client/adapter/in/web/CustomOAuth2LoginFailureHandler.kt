package org.example.oauth2.client.adapter.`in`.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.example.common.properties.FrontendProperties
import org.slf4j.LoggerFactory
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.authentication.AuthenticationFailureHandler
import org.springframework.stereotype.Component
import org.springframework.web.util.UriComponentsBuilder

@Component
class CustomOAuth2LoginFailureHandler(
    private val frontendProperties: FrontendProperties,
) : AuthenticationFailureHandler {

    override fun onAuthenticationFailure(
        request: HttpServletRequest,
        response: HttpServletResponse,
        exception: AuthenticationException,
    ) {
        log.warn("[auth] OAuth2 login failed. message={}", exception.message)

        val redirectUri = UriComponentsBuilder
            .fromUriString(frontendProperties.failureRedirectUri())
            .queryParam(ERROR_PARAM_NAME, ERROR_PARAM_VALUE)
            .build()
            .toUriString()

        response.sendRedirect(redirectUri)
    }

    private companion object {
        private val log = LoggerFactory.getLogger(CustomOAuth2LoginFailureHandler::class.java)
        private const val ERROR_PARAM_NAME = "error"
        private const val ERROR_PARAM_VALUE = "oauth2_login_failed"
    }
}
