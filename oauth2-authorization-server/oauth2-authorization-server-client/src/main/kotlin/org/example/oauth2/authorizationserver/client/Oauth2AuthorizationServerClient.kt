package org.example.oauth2.authorizationserver.client

import com.google.protobuf.BoolValue
import com.google.protobuf.StringValue
import java.util.concurrent.CompletableFuture

interface Oauth2AuthorizationServerClient {

    fun findAccessToken(clientRegistrationId: String, username: String): CompletableFuture<StringValue>

    fun findRefreshToken(clientRegistrationId: String, username: String): CompletableFuture<StringValue>

    fun registerBlacklist(accessToken: String): CompletableFuture<BoolValue>

    fun existsBlacklist(accessToken: String): CompletableFuture<BoolValue>

    fun saveTokens(
        clientRegistrationId: String,
        email: String,
        claims: Map<String, Any?>,
        accessToken: String,
        refreshToken: String?,
    ): CompletableFuture<BoolValue>

    fun removeTokens(email: String): CompletableFuture<BoolValue>
}
