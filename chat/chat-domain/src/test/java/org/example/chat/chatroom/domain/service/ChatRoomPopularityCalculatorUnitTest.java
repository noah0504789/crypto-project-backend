package org.example.chat.chatroom.domain.service;

import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ChatRoomPopularityCalculatorUnitTest {

    @Test
    @DisplayName("msgCnt를 popularity 점수로 변환한다")
    void calculate_shouldReturnMsgCntAsScore() {
        // given
        ChatRoom room = room(15L);

        // when
        double score = ChatRoomPopularityCalculator.calculate(room);

        // then
        assertThat(score).isEqualTo(15.0);
    }

    @Test
    @DisplayName("msgCnt가 0이면 popularity는 0이다")
    void calculate_shouldReturnZero_whenMsgCntIsZero() {
        // given
        ChatRoom room = room(0L);

        // when
        double score = ChatRoomPopularityCalculator.calculate(room);

        // then
        assertThat(score).isZero();
    }

    @Test
    @DisplayName("msgCnt가 null이면 popularity는 0이다")
    void calculate_shouldReturnZero_whenMsgCntIsNull() {
        // given
        ChatRoom room = room(null);

        // when
        double score = ChatRoomPopularityCalculator.calculate(room);

        // then
        assertThat(score).isZero();
    }

    @Test
    @DisplayName("ChatRoom이 null이면 popularity는 0이다")
    void calculate_shouldReturnZero_whenRoomIsNull() {
        // when
        double score = ChatRoomPopularityCalculator.calculate(null);

        // then
        assertThat(score).isZero();
    }

    private ChatRoom room(Long msgCnt) {
        return ChatRoom.rehydrate(
                "room-1",
                "host-1",
                "title",
                "description",
                ChatRoomCategory.FREE,
                Set.of("host-1"),
                msgCnt,
                LocalDateTime.of(2026, 1, 1, 10, 0)
        );
    }

}
