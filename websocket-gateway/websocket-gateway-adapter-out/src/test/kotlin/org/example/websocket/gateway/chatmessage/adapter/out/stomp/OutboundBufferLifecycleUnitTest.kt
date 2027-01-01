package org.example.websocket.gateway.chatmessage.adapter.out.stomp

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.example.common.properties.ApiPathProperties
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.example.websocket.gateway.chatroom.adapter.out.stomp.BadgeCoalesceProperties
import org.example.websocket.gateway.chatroom.adapter.out.stomp.CoalescingMyChatRoomBadgeAdapter
import org.example.websocket.gateway.chatroom.adapter.out.stomp.DirectStompMyChatRoomBadgeAdapter
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.example.websocket.gateway.websocket.adapter.out.config.OutboundSchedulerConfig
import org.example.websocket.gateway.websocket.adapter.out.stomp.DirectStompSessionSender
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.springframework.messaging.Message
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.converter.MappingJackson2MessageConverter
import org.springframework.messaging.simp.SimpMessagingTemplate
import java.time.Instant
import java.util.concurrent.Callable
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class OutboundBufferLifecycleUnitTest {

    private val registry = SimpleMeterRegistry()
    private val scheduler = mock(ScheduledExecutorService::class.java)
    private val cache = LocalSessionCache()
    private val sent = mutableListOf<Message<*>>()
    private val channel = MessageChannel { message, _ -> sent.add(message) }

    @Test
    @DisplayName("채팅 배칭은 설정한 간격으로 비우고, 종료할 때 남은 메시지를 보낸다")
    fun chatBatch() {
        cache.registerRoomSubscription("s", "sub", "r")
        val sut = BatchingChatMessageBroadcastAdapter(
            StompChatMessageBroadcastAdapter(SimpMessagingTemplate(channel).apply { messageConverter = CONVERTER }, cache),
            ChatMessageBatchProperties(100L, 300),
            scheduler,
            registry,
        )

        sut.start()
        scheduledTask(100L).run()
        assertThat(sent).isEmpty()

        sut.broadcast(ChatMessageBroadcastCommand("m1", "r", "w", "1", 1L, null), "tx")
        sut.broadcast(ChatMessageBroadcastCommand("m2", "r", "w", "2", 2L, null), "tx")
        assertThat(registry.get("chat.message.batch.pending.rooms").gauge().value()).isEqualTo(1.0)
        sut.stop()

        assertThat(sent).hasSize(1)
        assertThat(registry.get("chat.message.batch.buffered").counter().count()).isEqualTo(2.0)
        assertThat(registry.get("chat.message.batch.frames").counter().count()).isEqualTo(1.0)
        assertThat(registry.get("chat.message.batch.size").summary().totalAmount()).isEqualTo(2.0)
        assertThat(registry.get("chat.message.batch.pending.rooms").gauge().value()).isZero()
    }

    @Test
    @DisplayName("뱃지는 설정한 간격으로 비우고, 시각이 없는 뱃지는 나중 것을 보낸다")
    fun badgeCoalesce() {
        cache.register("s", "u")
        cache.registerBadgeSubscription("s", "sub")
        val sut = CoalescingMyChatRoomBadgeAdapter(badgeDelegate(), BadgeCoalesceProperties(200L), scheduler, registry)

        sut.start()
        sut.send(MyChatRoomBadgeCommand("r", setOf("u"), "first", Instant.EPOCH), "tx")
        sut.send(MyChatRoomBadgeCommand("r", setOf("u"), "second", null), "tx")
        assertThat(registry.get("chat.badge.pending").gauge().value()).isEqualTo(1.0)
        scheduledTask(200L).run()

        assertThat(sent.map { String(it.payload as ByteArray) }).singleElement().asString().contains("second")
        assertThat(registry.get("chat.badge.coalesced").counter().count()).isEqualTo(1.0)
        assertThat(registry.get("chat.badge.flush").timer().count()).isEqualTo(1)

        sut.send(MyChatRoomBadgeCommand("r", setOf("u"), "third", null), "tx")
        sut.stop()
        assertThat(sent).hasSize(2)
    }

    @Test
    @DisplayName("비우는 중 예외가 나도 스케줄러 밖으로 던지지 않는다")
    fun flushSwallowsException() {
        val delegate = mock(DirectStompMyChatRoomBadgeAdapter::class.java) { throw IllegalStateException("x") }
        val sut = CoalescingMyChatRoomBadgeAdapter(delegate, BadgeCoalesceProperties(200L), scheduler, registry)
        sut.send(MyChatRoomBadgeCommand("r", setOf("u"), "1", null), "tx")

        assertThatCode { sut.flush() }.doesNotThrowAnyException()
    }

    @Test
    @DisplayName("직접 전송은 채널이 거절하거나 예외가 나면 false를 돌려준다")
    fun directSendFailure() {
        assertThat(DirectStompSessionSender({ _, _ -> false }, CONVERTER).send("/d", "s", "sub", "p")).isFalse()
        assertThat(DirectStompSessionSender({ _, _ -> error("x") }, CONVERTER).send("/d", "s", "sub", "p")).isFalse()
    }

    @Test
    @DisplayName("두 스케줄러는 이름이 다른 데몬 스레드를 쓴다")
    fun schedulerThreads() {
        val config = OutboundSchedulerConfig()

        mapOf(
            "chat-batch-" to config.chatMessageBatchScheduler(),
            "badge-coalesce-" to config.badgeCoalesceScheduler(),
        ).forEach { (name, executor) ->
            val thread = executor.submit(Callable { Thread.currentThread() }).get(5, TimeUnit.SECONDS)
            executor.shutdownNow()

            assertThat(thread.name).isEqualTo(name)
            assertThat(thread.isDaemon).isTrue()
        }
    }

    private fun badgeDelegate() = DirectStompMyChatRoomBadgeAdapter(
        cache,
        DirectStompSessionSender(channel, CONVERTER),
        ApiPathProperties(
            null, ApiPathProperties.Stomp("/msg", "/user"), null, null, null, null, null, null, null, null, null,
        ),
        registry,
    )

    private fun scheduledTask(windowMs: Long): Runnable {
        val captor = ArgumentCaptor.forClass(Runnable::class.java)
        verify(scheduler)
            .scheduleWithFixedDelay(captor.capture(), eq(windowMs), eq(windowMs), eq(TimeUnit.MILLISECONDS))
        return captor.value
    }

    private companion object {
        val CONVERTER = MappingJackson2MessageConverter()
    }
}
