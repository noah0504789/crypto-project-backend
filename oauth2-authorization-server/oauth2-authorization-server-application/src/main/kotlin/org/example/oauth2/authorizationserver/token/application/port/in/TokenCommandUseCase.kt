package org.example.oauth2.authorizationserver.token.application.port.`in`

import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand

interface TokenCommandUseCase {

    fun registerBlacklist(accessToken: String)

    fun saveAuthorizedClient(command: AuthorizedClientSaveCommand): Boolean

    fun removeAuthorizedClient(email: String): Boolean
}
