package org.example.oauth2.authorizationserver.adapter.`in`.grpc

import com.google.protobuf.BoolValue
import com.google.protobuf.StringValue
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.grpc.auth.GrpcExistsBlacklistTokenRequest
import org.example.grpc.auth.GrpcFindAccessTokenRequest
import org.example.grpc.auth.GrpcFindRefreshTokenRequest
import org.example.grpc.auth.GrpcRegisterBlacklistTokenRequest
import org.example.grpc.auth.RemoveAuthorizedClientRequest
import org.example.grpc.auth.SaveAuthorizedClientRequest
import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenCommandUseCase
import org.example.oauth2.authorizationserver.token.application.port.`in`.TokenQueryUseCase
import org.example.oauth2.authorizationserver.token.application.service.command.AuthorizedClientSaveCommand
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.mockito.Mockito.mock

class GrpcAuthServicesUnitTest {

    private val command = mock(TokenCommandUseCase::class.java)
    private val query = mock(TokenQueryUseCase::class.java)

    @Test
    @DisplayName("저장된 access·refresh token을 돌려준다")
    fun findTokens() {
        given(query.findAccessToken("reg", "user")).willReturn("at")
        given(query.findRefreshToken("reg", "user")).willReturn("rt")
        val access = RecordingObserver<StringValue>()
        val refresh = RecordingObserver<StringValue>()

        GrpcAccessTokenService(query).findValue(accessRequest(), access)
        GrpcRefreshTokenService(query).findValue(
            GrpcFindRefreshTokenRequest.newBuilder().setClientRegistrationId("reg").setUsername("user").build(),
            refresh,
        )

        assertThat(access.events).containsExactly(StringValue.of("at"), COMPLETED)
        assertThat(refresh.events).containsExactly(StringValue.of("rt"), COMPLETED)
    }

    @Test
    @DisplayName("저장된 토큰이 없으면 응답을 보내지 않고 NPE가 난다")
    fun missingToken() {
        val observer = RecordingObserver<StringValue>()

        assertThatThrownBy { GrpcAccessTokenService(query).findValue(accessRequest(), observer) }
            .isInstanceOf(NullPointerException::class.java)
        assertThat(observer.events).isEmpty()
    }

    @Test
    @DisplayName("블랙리스트를 등록하고 조회 결과를 돌려준다")
    fun blacklist() {
        given(query.isBlacklisted("at")).willReturn(true)
        val sut = GrpcBlacklistTokenService(command, query)
        val register = RecordingObserver<BoolValue>()
        val exists = RecordingObserver<BoolValue>()

        sut.register(GrpcRegisterBlacklistTokenRequest.newBuilder().setAccessToken("at").build(), register)
        sut.exists(GrpcExistsBlacklistTokenRequest.newBuilder().setAccessToken("at").build(), exists)

        then(command).should().registerBlacklist("at")
        assertThat(register.events).containsExactly(BoolValue.of(true), COMPLETED)
        assertThat(exists.events).containsExactly(BoolValue.of(true), COMPLETED)
    }

    @Test
    @DisplayName("로그인 정보 저장과 삭제 요청의 값을 그대로 넘긴다")
    fun authorizedClient() {
        given(
            command.saveAuthorizedClient(
                AuthorizedClientSaveCommand("reg", "user", "at", "rt", mapOf("sub" to "user")),
            ),
        ).willReturn(true)
        val sut = GrpcAuthorizedClientService(command)
        val save = RecordingObserver<BoolValue>()
        val remove = RecordingObserver<BoolValue>()

        sut.save(
            SaveAuthorizedClientRequest.newBuilder()
                .setClientRegistrationId("reg")
                .setEmail("user")
                .setAccessToken("at")
                .setRefreshToken("rt")
                .putClaims("sub", "user")
                .build(),
            save,
        )
        sut.remove(RemoveAuthorizedClientRequest.newBuilder().setEmail("user").build(), remove)

        assertThat(save.events).containsExactly(BoolValue.of(true), COMPLETED)
        then(command).should().removeAuthorizedClient("user")
        assertThat(remove.events).containsExactly(BoolValue.of(false), COMPLETED)
    }

    private fun accessRequest(): GrpcFindAccessTokenRequest =
        GrpcFindAccessTokenRequest.newBuilder().setClientRegistrationId("reg").setUsername("user").build()

    private class RecordingObserver<T : Any> : StreamObserver<T> {
        val events = mutableListOf<Any>()

        override fun onNext(value: T) {
            events += value
        }

        override fun onError(t: Throwable) {
            events += t
        }

        override fun onCompleted() {
            events += COMPLETED
        }
    }

    private companion object {
        const val COMPLETED = "completed"
    }
}
