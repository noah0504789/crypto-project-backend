package org.example.websocket.gateway.chatmessage.adapter.out.stomp

import org.assertj.core.api.Assertions.assertThat
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessageBatchPayload
import org.example.websocket.gateway.chatmessage.adapter.out.stomp.payload.StompChatMessagePayload
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.then
import org.mockito.BDDMockito.willThrow
import org.mockito.Mockito.mock
import org.springframework.messaging.MessagingException
import org.springframework.messaging.simp.SimpMessagingTemplate

class StompChatMessageBroadcastAdapterUnitTest {

    private val template = mock(SimpMessagingTemplate::class.java)
    private val cache = LocalSessionCache()
    private val sut = StompChatMessageBroadcastAdapter(template, cache)
    private val command = ChatMessageBroadcastCommand("m", "r", "w", "안녕", 7L, "c")
    private val messages = listOf(StompChatMessagePayload.from(command))
    private val envelope = StompChatMessageBatchPayload("r", messages)

    @Test
    @DisplayName("로컬 구독자가 없으면 보내지 않는다")
    fun skipsWithoutSubscriber() {
        assertThat(sut.broadcast(command, "tx")).isFalse()
        assertThat(sut.hasLocalSubscriber("r")).isFalse()
        then(template).shouldHaveNoInteractions()
    }

    @Test
    @DisplayName("단건도 1건짜리 봉투로 방 목적지에 보낸다")
    fun sendsSingleAsEnvelope() {
        cache.registerRoomSubscription("s", "sub", "r")

        assertThat(sut.broadcast(command, "tx")).isTrue()

        then(template).should().convertAndSend("/topic/chat/r", envelope as Any)
    }

    @Test
    @DisplayName("묶음을 보내고, 전송이 실패하면 예외 없이 false를 돌려준다")
    fun sendsBatchAndSwallowsFailure() {
        cache.registerRoomSubscription("s", "sub", "r")

        assertThat(sut.broadcastBatch("r", messages, "tx")).isTrue()

        willThrow(MessagingException("x")).given(template).convertAndSend("/topic/chat/r", envelope as Any)
        assertThat(sut.broadcastBatch("r", messages, "tx")).isFalse()
        assertThat(sut.broadcast(command, "tx")).isFalse()
    }
}
