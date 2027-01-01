package org.example.oauth2.client.token.adapter.out.grpc

import com.google.protobuf.BoolValue
import com.google.protobuf.StringValue
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.oauth2.authorizationserver.client.Oauth2AuthorizationServerClient
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import java.util.concurrent.CompletableFuture

class GrpcAuthServerTokenAdapterUnitTest {

    private val client = mock(Oauth2AuthorizationServerClient::class.java)
    private val adapter = GrpcAuthServerTokenAdapter(client)

    @Test
    @DisplayName("access token 과 refresh token 을 서로 바꾸지 않고 읽는다")
    fun findsTokens() {
        given(client.findAccessToken("google", EMAIL)).willReturn(done(StringValue.of("access")))
        given(client.findRefreshToken("google", EMAIL)).willReturn(done(StringValue.of("refresh")))

        assertThat(adapter.findAccessToken("google", EMAIL)).isEqualTo("access")
        assertThat(adapter.findRefreshToken("google", EMAIL)).isEqualTo("refresh")
    }

    @Test
    @DisplayName("저장, 삭제, 차단 결과를 그대로 돌려준다")
    fun changesTokens() {
        val claims = mapOf<String, Any>("id" to "user-id")
        given(client.saveTokens("google", EMAIL, claims, "access", "refresh")).willReturn(done(BoolValue.of(true)))
        given(client.removeTokens(EMAIL)).willReturn(done(BoolValue.of(true)))
        given(client.registerBlacklist("access")).willReturn(done(BoolValue.of(false)))

        assertThat(adapter.saveTokens("google", EMAIL, claims, "access", "refresh")).isTrue()
        assertThat(adapter.removeTokens(EMAIL)).isTrue()
        assertThat(adapter.registerBlacklist("access")).isFalse()
    }

    @Test
    @DisplayName("gRPC 오류는 감싸지 않고 그대로 던진다")
    fun rethrowsGrpcError() {
        val error = IllegalStateException("unavailable")
        given(client.removeTokens(EMAIL)).willReturn(CompletableFuture.failedFuture(error))

        assertThatThrownBy { adapter.removeTokens(EMAIL) }.isSameAs(error)
    }

    private fun <T> done(value: T): CompletableFuture<T> = CompletableFuture.completedFuture(value)

    private companion object {
        const val EMAIL = "user@test.com"
    }
}
