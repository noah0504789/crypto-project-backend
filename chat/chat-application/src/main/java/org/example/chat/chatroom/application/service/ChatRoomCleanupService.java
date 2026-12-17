package org.example.chat.chatroom.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatroom.application.port.in.ChatRoomCleanupUseCase;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 닫힌 방의 메시지·멤버십을 정리한다(하루 한 번 실행). 방을 닫는 원자 연산이 cleanupPending=true 를 함께 남기므로, 정리가 실패하거나
 * 서버가 죽어도 다음 실행에 다시 정리된다. 닫힌 방은 조회에서 걸러지고 다시 참여할 수 없어, 정리가 늦어도 사용자에게 보이지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatRoomCleanupService implements ChatRoomCleanupUseCase {

    private final ChatRoomPersistencePort persistence;

    @Override
    public int cleanupClosedRooms(int batchSize) {
        int total = 0;

        while (true) {
            List<String> roomIds = persistence.findRoomIdsPendingCleanup(batchSize);
            int cleaned = cleanupEach(roomIds);
            total += cleaned;

            // 실패한 방은 표시가 남아 다음 조회에 다시 잡히므로, 한 묶음에서 하나도 못 지우면 다음 실행으로 넘긴다.
            if (roomIds.size() < batchSize || cleaned == 0) {
                return total;
            }
        }
    }

    private int cleanupEach(List<String> roomIds) {
        int cleaned = 0;

        for (String roomId : roomIds) {
            try {
                persistence.cleanupClosedRoom(roomId);
                cleaned++;
            } catch (RuntimeException e) {
                log.warn("[chatroom] closed room cleanup failed, retry next run. roomId={}", roomId, e);
            }
        }

        return cleaned;
    }
}
