package org.example.oauth2.client.adapter.`in`.authorizedclient

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository
import org.springframework.stereotype.Component

@Component
class CustomOAuth2AuthorizedClientRepository(
    private val authorizedClientService: OAuth2AuthorizedClientService,
) : OAuth2AuthorizedClientRepository {

    override fun <T : OAuth2AuthorizedClient> loadAuthorizedClient(
        clientRegistrationId: String,
        principal: Authentication,
        request: HttpServletRequest,
    ): T? = authorizedClientService.loadAuthorizedClient(clientRegistrationId, principal.name)

    override fun saveAuthorizedClient(
        authorizedClient: OAuth2AuthorizedClient,
        principal: Authentication,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) {
        authorizedClientService.saveAuthorizedClient(authorizedClient, principal)
    }

    override fun removeAuthorizedClient(
        clientRegistrationId: String,
        principal: Authentication,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) {
        authorizedClientService.removeAuthorizedClient(clientRegistrationId, principal.name)
    }
}
