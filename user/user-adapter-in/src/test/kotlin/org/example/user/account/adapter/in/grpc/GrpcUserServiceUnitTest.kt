package org.example.user.account.adapter.`in`.grpc

import com.google.protobuf.util.Timestamps
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.example.grpc.user.GrpcFindByEmailRequest
import org.example.grpc.user.GrpcFindByEmailResponse
import org.example.grpc.user.GrpcSignUpOauth2Request
import org.example.grpc.user.GrpcSignUpOauth2Response
import org.example.grpc.user.GrpcUser
import org.example.user.account.application.port.`in`.UserCommandUseCase
import org.example.user.account.application.port.`in`.UserQueryUseCase
import org.example.user.account.application.service.command.SignUpOauth2Command
import org.example.user.account.domain.model.User
import org.example.user.role.domain.model.RoleEnum
import org.example.user.role.domain.model.UserRole
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import java.time.Instant
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

class GrpcUserServiceUnitTest {

    private val queries = mock(UserQueryUseCase::class.java)
    private val commands = mock(UserCommandUseCase::class.java)
    private val service = GrpcUserService(queries, commands, GrpcUserMapper())

    @Test
    @DisplayName("이메일로 찾은 사용자의 모든 필드를 응답에 담고 id 에는 publicId 를 넣는다")
    fun findsUserByEmail() {
        given(queries.findByEmailWithRoles("a@test.com")).willReturn(Optional.of(USER))
        val observer = RecordingObserver<GrpcFindByEmailResponse>()

        service.findByEmail(GrpcFindByEmailRequest.newBuilder().setEmail("a@test.com").build(), observer)

        assertThat(observer.values).containsExactly(GrpcFindByEmailResponse.newBuilder().setUser(GRPC_USER).build())
        assertThat(observer.completed).isTrue()
    }

    @Test
    @DisplayName("이메일에 맞는 사용자가 없으면 user 를 비운 응답을 보낸다")
    fun returnsEmptyResponseWhenAbsent() {
        given(queries.findByEmailWithRoles("a@test.com")).willReturn(Optional.empty())
        val observer = RecordingObserver<GrpcFindByEmailResponse>()

        service.findByEmail(GrpcFindByEmailRequest.newBuilder().setEmail("a@test.com").build(), observer)

        assertThat(observer.values).singleElement().satisfies({ assertThat(it.hasUser()).isFalse() })
        assertThat(observer.completed).isTrue()
    }

    @Test
    @DisplayName("OAuth2 가입 요청을 Command 로 바꿔 넘기고 저장된 사용자를 돌려준다")
    fun signsUpOauth2User() {
        given(commands.signUpOauth2(SignUpOauth2Command("sub", "a@test.com", "noah"))).willReturn(USER)
        val observer = RecordingObserver<GrpcSignUpOauth2Response>()

        service.signUpOauth2(
            GrpcSignUpOauth2Request.newBuilder().setSub("sub").setEmail("a@test.com").setNickname("noah").build(),
            observer,
        )

        assertThat(observer.values).containsExactly(GrpcSignUpOauth2Response.newBuilder().setUser(GRPC_USER).build())
        assertThat(observer.completed).isTrue()
    }

    private class RecordingObserver<T> : StreamObserver<T> {
        val values = mutableListOf<T>()
        var completed = false

        override fun onNext(value: T) {
            values += value
        }

        override fun onError(error: Throwable) = throw AssertionError(error)

        override fun onCompleted() {
            completed = true
        }
    }

    private companion object {
        val PUBLIC_ID: UUID = UUID.randomUUID()
        val USER: User = User.rehydrate(
            1L, PUBLIC_ID, "sub", "a@test.com", "noah", null,
            setOf(UserRole(RoleEnum.USER, Instant.EPOCH)), LocalDateTime.of(2026, 1, 1, 9, 0), null,
        )
        val GRPC_USER: GrpcUser = GrpcUser.newBuilder()
            .setId(PUBLIC_ID.toString())
            .setSub("sub")
            .setNickname("noah")
            .setEmail("a@test.com")
            .addRoles("ROLE_USER")
            .setCreatedAt(Timestamps.parse("2026-01-01T00:00:00Z"))
            .build()
    }
}
