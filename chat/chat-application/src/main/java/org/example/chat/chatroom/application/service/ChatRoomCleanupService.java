package org.example.chat.chatroom.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatroom.application.port.in.ChatRoomCleanupUseCase;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.springframework.stereotype.Service;

/**
 * 닫힌 방의 메시지·멤버십을 정리한다. 방을 닫는 원자 연산이 cleanupPending=true 를 함께 남기므로, 정리가 실패하거나
 * 서버가 죽어도 다음 주기에 다시 정리된다. 닫힌 방은 조회에서 걸러지고 다시 참여할 수 없어, 정리가 늦어도 사용자에게 보이지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatRoomCleanupService implements ChatRoomCleanupUseCase {

    private final ChatRoomPersistencePort persistence;

    @Override
    public int cleanupClosedRooms(int limit) {
        int cleaned = 0;

        for (String roomId : persistence.findRoomIdsPendingCleanup(limit)) {
            try {
                persistence.cleanupClosedRoom(roomId);
                cleaned++;
            } catch (RuntimeException e) {
                log.warn("[chatroom] closed room cleanup failed, retry next round. roomId={}", roomId, e);
            }
        }

        return cleaned;
    }
}
