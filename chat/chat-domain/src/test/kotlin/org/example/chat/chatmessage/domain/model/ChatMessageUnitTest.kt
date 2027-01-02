package org.example.chat.chatmessage.domain.model

import org.assertj.core.api.Assertions.assertThat
import org.example.chat.chatroom.domain.service.MyChatRoomScoreCalculator
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDateTime

class ChatMessageUnitTest {

    @Test
    @DisplayName("저장된 시각을 서울 시각으로 복원하고 다시 같은 시각으로 바꾼다")
    fun convertsTime() {
        val message = ChatMessage.rehydrate("m-1", "r-1", "w-1", "hi", INSTANT)

        assertThat(message.createdAt).isEqualTo(LocalDateTime.of(2026, 1, 1, 10, 0))
        assertThat(message.createdAtInstant()).isEqualTo(INSTANT)
        assertThat(message.createdAtEpochMillis()).isEqualTo(INSTANT.toEpochMilli())
    }

    @Test
    @DisplayName("ID 가 같으면 같은 메시지다")
    fun equalsById() {
        val message = ChatMessage.rehydrate("m-1", "r-1", "w-1", "hi", INSTANT)

        assertThat(message).isEqualTo(ChatMessage.rehydrate("m-1", "r-2", "w-2", "bye", INSTANT))
        assertThat(message).isNotEqualTo(ChatMessage.rehydrate("m-2", "r-1", "w-1", "hi", INSTANT))
        assertThat(message.equals("m-1")).isFalse()
    }

    @Test
    @DisplayName("안읽은 방 점수에만 가중치를 더한다")
    fun calculatesScore() {
        assertThat(MyChatRoomScoreCalculator.unread(5)).isEqualTo(100_000_000_000_005L)
        assertThat(MyChatRoomScoreCalculator.read(5)).isEqualTo(5L)
    }

    private companion object {
        val INSTANT: Instant = Instant.parse("2026-01-01T01:00:00Z")
    }
}
