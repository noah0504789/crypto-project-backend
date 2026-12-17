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
}
