package org.example.oauth2.client.adapter.`in`.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.example.common.properties.FrontendProperties
import org.example.oauth2.client.properties.InternalAuthServerProperties
import org.springframework.http.HttpHeaders
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient
import org.springframework.security.oauth2.client.endpoint.TokenExchangeGrantRequest
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.web.authentication.AuthenticationSuccessHandler
import org.springframework.stereotype.Component
import org.springframework.web.util.UriComponentsBuilder

@Component
class CustomOAuth2LoginSuccessHandler(
    private val tokenExchangeResponseClient: OAuth2AccessTokenResponseClient<TokenExchangeGrantRequest>,
    private val clientRegistrationRepository: ClientRegistrationRepository,
    private val oAuth2AuthorizedClientService: OAuth2AuthorizedClientService,
    private val refreshTokenCookies: RefreshTokenCookies,
    private val internalAuthServerProperties: InternalAuthServerProperties,
    private val frontendProperties: FrontendProperties,
) : AuthenticationSuccessHandler {

    override fun onAuthenticationSuccess(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authentication: Authentication,
    ) {
        val authenticationToken = authentication as OAuth2AuthenticationToken
        val authorizedClient = oAuth2AuthorizedClientService.loadAuthorizedClient<OAuth2AuthorizedClient?>(
            authenticationToken.authorizedClientRegistrationId,
            authenticationToken.name,
        ) ?: return writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "authorized client not found")

        val internalClientRegistration =
            clientRegistrationRepository.findByRegistrationId(internalAuthServerProperties.clientRegistrationId)
                ?: return writeError(
                    response,
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "internal client registration not found",
                )

        val tokenResponse = tokenExchangeResponseClient.getTokenResponse(
            TokenExchangeGrantRequest(internalClientRegistration, authorizedClient.accessToken, null),
        )
        val refreshToken = tokenResponse.refreshToken
            ?: return writeError(response, HttpServletResponse.SC_BAD_GATEWAY, "refresh token not issued")

        val spaRedirectUri = UriComponentsBuilder
            .fromUriString(frontendProperties.successRedirectUri())
            .queryParam("accessToken", tokenResponse.accessToken.tokenValue)
            .build()
            .toUriString()
        val refreshTokenCookie = refreshTokenCookies.getResponseCookie(refreshToken.tokenValue)

        response.setHeader(HttpHeaders.SET_COOKIE, refreshTokenCookie.toString())
        response.sendRedirect(spaRedirectUri)
    }

    private fun writeError(response: HttpServletResponse, status: Int, message: String) {
        response.status = status
        response.writer.write(message)
    }
}
