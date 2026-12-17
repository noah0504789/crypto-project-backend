package org.example.chat.chatroom.application.port.in;

public interface ChatRoomCleanupUseCase {

    /** 닫혔지만 정리가 남은 방을 batchSize 개씩 남김없이 정리하고, 정리한 방 수를 돌려준다. */
    int cleanupClosedRooms(int batchSize);
}
