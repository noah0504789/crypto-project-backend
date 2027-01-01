package org.example.oauth2.authorizationserver.client

import com.google.protobuf.BoolValue
import com.google.protobuf.StringValue
import io.grpc.CallOptions
import io.grpc.Channel
import io.grpc.ClientCall
import io.grpc.Metadata
import io.grpc.MethodDescriptor
import io.grpc.Status
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.grpc.auth.GrpcExistsBlacklistTokenRequest
import org.example.grpc.auth.GrpcFindAccessTokenRequest
import org.example.grpc.auth.GrpcFindRefreshTokenRequest
import org.example.grpc.auth.GrpcRegisterBlacklistTokenRequest
import org.example.grpc.auth.RemoveAuthorizedClientRequest
import org.example.grpc.auth.SaveAuthorizedClientRequest
import org.example.oauth2.authorizationserver.client.properties.GrpcOauth2AuthorizationServerClientProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration

class GrpcOauth2AuthorizationServerClientRequestUnitTest {

    private val channel = RecordingChannel()
    private val sut = GrpcOauth2AuthorizationServerClient(
        GrpcOauth2AuthorizationServerClientProperties(Duration.ofSeconds(3)),
    ).also { ReflectionTestUtils.setField(it, "channel", channel) }

    @Test
    @DisplayName("토큰 조회는 client와 사용자를 담아 보낸다")
    fun findTokens() {
        channel.response = StringValue.of("token")

        assertThat(sut.findAccessToken(REGISTRATION_ID, EMAIL).join().value).isEqualTo("token")
        assertThat(channel.request).isEqualTo(
            GrpcFindAccessTokenRequest.newBuilder().setClientRegistrationId(REGISTRATION_ID).setUsername(EMAIL).build(),
        )

        assertThat(sut.findRefreshToken(REGISTRATION_ID, EMAIL).join().value).isEqualTo("token")
        assertThat(channel.request).isEqualTo(
            GrpcFindRefreshTokenRequest.newBuilder().setClientRegistrationId(REGISTRATION_ID).setUsername(EMAIL).build(),
        )
        assertThat(channel.options.deadline).isNotNull()
    }

    @Test
    @DisplayName("블랙리스트 등록·조회와 토큰 삭제 요청에 값을 그대로 담는다")
    fun blacklistAndRemove() {
        channel.response = BoolValue.of(true)

        assertThat(sut.registerBlacklist("at").join().value).isTrue()
        assertThat(channel.request)
            .isEqualTo(GrpcRegisterBlacklistTokenRequest.newBuilder().setAccessToken("at").build())

        assertThat(sut.existsBlacklist("at").join().value).isTrue()
        assertThat(channel.request)
            .isEqualTo(GrpcExistsBlacklistTokenRequest.newBuilder().setAccessToken("at").build())

        assertThat(sut.removeTokens(EMAIL).join().value).isTrue()
        assertThat(channel.request).isEqualTo(RemoveAuthorizedClientRequest.newBuilder().setEmail(EMAIL).build())
    }

    @Test
    @DisplayName("토큰 저장은 클레임 값을 문자열로 바꿔 보낸다")
    fun saveTokens() {
        channel.response = BoolValue.of(true)
        val claims = mapOf("sub" to EMAIL, "exp" to 1778740200L, "roles" to listOf("ROLE_USER"))

        assertThat(sut.saveTokens(REGISTRATION_ID, EMAIL, claims, "at", "rt").join().value).isTrue()

        assertThat(channel.request).isEqualTo(
            SaveAuthorizedClientRequest.newBuilder()
                .setClientRegistrationId(REGISTRATION_ID)
                .setEmail(EMAIL)
                .setAccessToken("at")
                .setRefreshToken("rt")
                .putClaims("sub", EMAIL)
                .putClaims("exp", "1778740200")
                .putClaims("roles", "[ROLE_USER]")
                .build(),
        )
    }

    @Test
    @DisplayName("refresh token이 없으면 요청을 보내지 못하고 NPE가 난다")
    fun saveTokensWithoutRefreshToken() {
        assertThatThrownBy { sut.saveTokens(REGISTRATION_ID, EMAIL, mapOf("sub" to EMAIL), "at", null) }
            .isInstanceOf(NullPointerException::class.java)
        assertThat(channel.request).isNull()
    }

    private class RecordingChannel : Channel() {
        var response: Any? = null
        var request: Any? = null
        lateinit var options: CallOptions

        override fun authority(): String = "test"

        override fun <Q : Any?, R : Any?> newCall(
            method: MethodDescriptor<Q, R>,
            callOptions: CallOptions,
        ): ClientCall<Q, R> = object : ClientCall<Q, R>() {
            private lateinit var listener: Listener<R>

            override fun start(responseListener: Listener<R>, headers: Metadata) {
                options = callOptions
                listener = responseListener
            }

            override fun request(numMessages: Int) = Unit

            override fun cancel(message: String?, cause: Throwable?) = Unit

            override fun sendMessage(message: Q) {
                request = message
            }

            @Suppress("UNCHECKED_CAST")
            override fun halfClose() {
                listener.onMessage(response as R)
                listener.onClose(Status.OK, Metadata())
            }
        }
    }

    private companion object {
        const val REGISTRATION_ID = "my-authorization-server"
        const val EMAIL = "user@test.com"
    }
}
