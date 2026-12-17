package org.example.chat.chatroom.application.service;

import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;

@ExtendWith(MockitoExtension.class)
class ChatRoomCleanupServiceUnitTest {

    @Mock
    private ChatRoomPersistencePort persistence;

    private ChatRoomCleanupService sut;

    @BeforeEach
    void setUp() {
        sut = new ChatRoomCleanupService(persistence);
    }

    @Test
    @DisplayName("정리가 남은 닫힌 방을 정리하고, 한 방이 실패해도 나머지를 계속 정리한다(실패한 방은 다음 주기에 다시)")
    void cleanupClosedRooms_continuesAfterFailure() {
        given(persistence.findRoomIdsPendingCleanup(10)).willReturn(List.of("room-1", "room-2", "room-3"));
        doAnswer(invocation -> {
            if ("room-2".equals(invocation.getArgument(0))) {
                throw new RuntimeException("mongo down");
            }
            return null;
        }).when(persistence).cleanupClosedRoom(anyString());

        int cleaned = sut.cleanupClosedRooms(10);

        assertThat(cleaned).isEqualTo(2);
        then(persistence).should().cleanupClosedRoom("room-1");
        then(persistence).should().cleanupClosedRoom("room-3");
    }

    @Test
    @DisplayName("한 묶음이 가득 차면 남은 방이 없을 때까지 다음 묶음을 이어서 정리한다")
    void cleanupClosedRooms_repeatsUntilDrained() {
        given(persistence.findRoomIdsPendingCleanup(2))
                .willReturn(List.of("room-1", "room-2"))
                .willReturn(List.of("room-3"));

        int cleaned = sut.cleanupClosedRooms(2);

        assertThat(cleaned).isEqualTo(3);
        then(persistence).should(times(2)).findRoomIdsPendingCleanup(2);
    }

    @Test
    @DisplayName("한 묶음에서 하나도 정리하지 못하면 같은 방을 반복하지 않고 다음 실행으로 넘긴다")
    void cleanupClosedRooms_stopsWhenNoProgress() {
        given(persistence.findRoomIdsPendingCleanup(2)).willReturn(List.of("room-1", "room-2"));
        doThrow(new RuntimeException("mongo down")).when(persistence).cleanupClosedRoom(anyString());

        int cleaned = sut.cleanupClosedRooms(2);

        assertThat(cleaned).isZero();
        then(persistence).should(times(1)).findRoomIdsPendingCleanup(2);
    }
}
