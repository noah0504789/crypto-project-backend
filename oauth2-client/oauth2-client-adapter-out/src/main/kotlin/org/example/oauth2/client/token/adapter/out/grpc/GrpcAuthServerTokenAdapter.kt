package org.example.oauth2.client.token.adapter.out.grpc

import org.example.common.grpc.client.GrpcFutures
import org.example.oauth2.authorizationserver.client.Oauth2AuthorizationServerClient
import org.example.oauth2.client.token.application.port.out.AuthServerTokenPort
import org.springframework.stereotype.Service

@Service
class GrpcAuthServerTokenAdapter(
    private val authorizationServerClient: Oauth2AuthorizationServerClient,
) : AuthServerTokenPort {

    override fun findAccessToken(clientRegistrationId: String, username: String): String? =
        GrpcFutures.join(authorizationServerClient.findAccessToken(clientRegistrationId, username)).value

    override fun findRefreshToken(clientRegistrationId: String, username: String): String? =
        GrpcFutures.join(authorizationServerClient.findRefreshToken(clientRegistrationId, username)).value

    override fun registerBlacklist(accessToken: String): Boolean =
        GrpcFutures.join(authorizationServerClient.registerBlacklist(accessToken)).value

    override fun saveTokens(
        clientRegistrationId: String,
        email: String,
        claims: Map<String, Any>,
        accessToken: String,
        refreshToken: String?,
    ): Boolean = GrpcFutures.join(
        authorizationServerClient.saveTokens(clientRegistrationId, email, claims, accessToken, refreshToken),
    ).value

    override fun removeTokens(email: String): Boolean =
        GrpcFutures.join(authorizationServerClient.removeTokens(email)).value
}
