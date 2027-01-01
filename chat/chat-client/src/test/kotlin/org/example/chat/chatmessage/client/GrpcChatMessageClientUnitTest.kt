package org.example.chat.chatmessage.client

import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.grpc.inprocess.InProcessChannelBuilder
import io.grpc.inprocess.InProcessServerBuilder
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.chat.chatmessage.client.properties.GrpcChatMessageClientProperties
import org.example.grpc.chatmessage.ChatMessageServiceGrpc
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteRequest
import org.example.grpc.chatmessage.GrpcChatMessageHardDeleteResponse
import org.example.grpc.chatmessage.GrpcChatMessageRequest
import org.example.grpc.chatmessage.GrpcChatMessageResponse
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletionException

class GrpcChatMessageClientUnitTest {

    private val name = UUID.randomUUID().toString()
    private val server = InProcessServerBuilder.forName(name).directExecutor().addService(Service()).build().start()
    private val channel = InProcessChannelBuilder.forName(name).directExecutor().build()

    @AfterEach
    fun tearDown() {
        channel.shutdownNow()
        server.shutdownNow()
    }

    @Test
    @DisplayName("저장과 삭제 요청을 서버로 보내고 응답을 그대로 돌려준다")
    fun callsServer() {
        val sut = client(Duration.ofSeconds(5))

        assertThat(sut.save(GrpcChatMessageRequest.newBuilder().setMessageId("m-1").build()).join().id).isEqualTo("m-1")
        assertThat(sut.hardDelete(GrpcChatMessageHardDeleteRequest.newBuilder().setMessageId("m-2").build()).join().messageId)
            .isEqualTo("m-2")
    }

    @Test
    @DisplayName("응답이 없으면 설정한 deadline 에 끝난다")
    fun appliesDeadline() {
        val sut = client(Duration.ofMillis(50))

        assertThatThrownBy { sut.save(GrpcChatMessageRequest.newBuilder().setMessageId(NO_REPLY).build()).join() }
            .isInstanceOf(CompletionException::class.java)
            .cause().isInstanceOfSatisfying(StatusRuntimeException::class.java) {
                assertThat(it.status.code).isEqualTo(Status.Code.DEADLINE_EXCEEDED)
            }
    }

    private fun client(deadline: Duration) = GrpcChatMessageClient(GrpcChatMessageClientProperties(deadline)).also {
        ReflectionTestUtils.setField(it, "channel", channel)
    }

    private class Service : ChatMessageServiceGrpc.ChatMessageServiceImplBase() {

        override fun save(request: GrpcChatMessageRequest, observer: StreamObserver<GrpcChatMessageResponse>) {
            if (request.messageId == NO_REPLY) {
                return
            }
            observer.onNext(GrpcChatMessageResponse.newBuilder().setId(request.messageId).build())
            observer.onCompleted()
        }

        override fun hardDelete(
            request: GrpcChatMessageHardDeleteRequest,
            observer: StreamObserver<GrpcChatMessageHardDeleteResponse>,
        ) {
            observer.onNext(GrpcChatMessageHardDeleteResponse.newBuilder().setMessageId(request.messageId).build())
            observer.onCompleted()
        }
    }

    private companion object {
        const val NO_REPLY = "no-reply"
    }
}
