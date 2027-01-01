package org.example.oauth2.authorizationserver.client

import com.google.protobuf.BoolValue
import com.google.protobuf.StringValue
import io.grpc.Channel
import io.grpc.stub.AbstractStub
import net.devh.boot.grpc.client.inject.GrpcClient
import org.example.common.grpc.client.GrpcFutures
import org.example.grpc.auth.AccessTokenServiceGrpc
import org.example.grpc.auth.AuthorizedClientServiceGrpc
import org.example.grpc.auth.BlacklistTokenServiceGrpc
import org.example.grpc.auth.GrpcExistsBlacklistTokenRequest
import org.example.grpc.auth.GrpcFindAccessTokenRequest
import org.example.grpc.auth.GrpcFindRefreshTokenRequest
import org.example.grpc.auth.GrpcRegisterBlacklistTokenRequest
import org.example.grpc.auth.RefreshTokenServiceGrpc
import org.example.grpc.auth.RemoveAuthorizedClientRequest
import org.example.grpc.auth.SaveAuthorizedClientRequest
import org.example.oauth2.authorizationserver.client.properties.GrpcOauth2AuthorizationServerClientProperties
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@Service
class GrpcOauth2AuthorizationServerClient(
    private val grpcOauth2AuthorizationServerClientProperties: GrpcOauth2AuthorizationServerClientProperties,
) : Oauth2AuthorizationServerClient {

    @GrpcClient("oauth2-authorization-server-client")
    private lateinit var channel: Channel

    override fun findAccessToken(clientRegistrationId: String, username: String): CompletableFuture<StringValue> {
        val request = GrpcFindAccessTokenRequest.newBuilder()
            .setClientRegistrationId(clientRegistrationId)
            .setUsername(username)
            .build()

        return GrpcFutures.toCompletableFuture(accessTokenStub().findValue(request))
    }

    override fun findRefreshToken(clientRegistrationId: String, username: String): CompletableFuture<StringValue> {
        val request = GrpcFindRefreshTokenRequest.newBuilder()
            .setClientRegistrationId(clientRegistrationId)
            .setUsername(username)
            .build()

        return GrpcFutures.toCompletableFuture(refreshTokenStub().findValue(request))
    }

    override fun registerBlacklist(accessToken: String): CompletableFuture<BoolValue> {
        val request = GrpcRegisterBlacklistTokenRequest.newBuilder().setAccessToken(accessToken).build()

        return GrpcFutures.toCompletableFuture(blacklistTokenStub().register(request))
    }

    override fun existsBlacklist(accessToken: String): CompletableFuture<BoolValue> {
        val request = GrpcExistsBlacklistTokenRequest.newBuilder().setAccessToken(accessToken).build()

        return GrpcFutures.toCompletableFuture(blacklistTokenStub().exists(request))
    }

    override fun saveTokens(
        clientRegistrationId: String,
        email: String,
        claims: Map<String, Any?>,
        accessToken: String,
        refreshToken: String?,
    ): CompletableFuture<BoolValue> {
        val request = SaveAuthorizedClientRequest.newBuilder()
            .setClientRegistrationId(clientRegistrationId)
            .setEmail(email)
            .putAllClaims(claims.mapValues { it.value.toString() })
            .setAccessToken(accessToken)
            .setRefreshToken(refreshToken)
            .build()

        return GrpcFutures.toCompletableFuture(authorizedClientStub().save(request))
    }

    override fun removeTokens(email: String): CompletableFuture<BoolValue> {
        val request = RemoveAuthorizedClientRequest.newBuilder().setEmail(email).build()

        return GrpcFutures.toCompletableFuture(authorizedClientStub().remove(request))
    }

    private fun accessTokenStub() = AccessTokenServiceGrpc.newFutureStub(channel).withDeadline()

    private fun refreshTokenStub() = RefreshTokenServiceGrpc.newFutureStub(channel).withDeadline()

    private fun blacklistTokenStub() = BlacklistTokenServiceGrpc.newFutureStub(channel).withDeadline()

    private fun authorizedClientStub() = AuthorizedClientServiceGrpc.newFutureStub(channel).withDeadline()

    private fun <S : AbstractStub<S>> S.withDeadline(): S =
        withDeadlineAfter(grpcOauth2AuthorizationServerClientProperties.deadlineMillis(), TimeUnit.MILLISECONDS)
}
