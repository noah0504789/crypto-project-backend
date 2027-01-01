package org.example.oauth2.client.user.adapter.out.grpc

import com.google.protobuf.Timestamp
import org.assertj.core.api.Assertions.assertThat
import org.example.grpc.user.GrpcFindByEmailResponse
import org.example.grpc.user.GrpcSignUpOauth2Response
import org.example.grpc.user.GrpcUser
import org.example.oauth2.client.user.application.service.result.UserAccountResult
import org.example.user.client.UserClient
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import java.time.Instant
import java.time.LocalDateTime
import java.util.concurrent.CompletableFuture

class GrpcUserAdapterUnitTest {

    private val client = mock(UserClient::class.java)
    private val adapter = GrpcUserAdapter(client)

    @Test
    @DisplayName("이메일로 찾은 회원을 한국 시각으로 바꿔 돌려준다")
    fun findsUser() {
        val response = GrpcFindByEmailResponse.newBuilder().setUser(user().setCreatedAt(CREATED_AT)).build()
        given(client.findByEmail(EMAIL)).willReturn(CompletableFuture.completedFuture(response))

        assertThat(adapter.findByEmail(EMAIL)).contains(result(LocalDateTime.of(2026, 1, 1, 10, 0, 0, 5)))
    }

    @Test
    @DisplayName("회원이 없으면 빈 값이다")
    fun returnsEmptyWhenMissing() {
        given(client.findByEmail(EMAIL))
            .willReturn(CompletableFuture.completedFuture(GrpcFindByEmailResponse.getDefaultInstance()))

        assertThat(adapter.findByEmail(EMAIL)).isEmpty()
    }

    @Test
    @DisplayName("가입한 회원을 돌려주고 가입 시각이 없으면 null 이다")
    fun signsUp() {
        val response = GrpcSignUpOauth2Response.newBuilder().setUser(user()).build()
        given(client.signUpOauth2("sub-1", EMAIL, "닉네임")).willReturn(CompletableFuture.completedFuture(response))

        assertThat(adapter.signUpOauth2("sub-1", EMAIL, "닉네임")).isEqualTo(result(null))
    }

    private fun user(): GrpcUser.Builder = GrpcUser.newBuilder()
        .setId("user-id").setSub("sub-1").setNickname("닉네임").setEmail(EMAIL).addRoles("USER").addRoles("ADMIN")

    private fun result(createdAt: LocalDateTime?): UserAccountResult =
        UserAccountResult("user-id", "sub-1", "닉네임", EMAIL, listOf("USER", "ADMIN"), createdAt)

    private companion object {
        const val EMAIL = "user@test.com"
        val CREATED_AT: Timestamp =
            Timestamp.newBuilder().setSeconds(Instant.parse("2026-01-01T01:00:00Z").epochSecond).setNanos(5).build()
    }
}
