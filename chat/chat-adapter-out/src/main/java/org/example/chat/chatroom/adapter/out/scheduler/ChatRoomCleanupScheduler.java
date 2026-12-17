package org.example.chat.chatroom.adapter.out.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatroom.application.port.in.ChatRoomCleanupUseCase;
import org.example.chat.chatroom.application.properties.ChatRoomCleanupProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ChatRoomCleanupScheduler {

    private final ChatRoomCleanupUseCase chatRoomCleanupUseCase;
    private final ChatRoomCleanupProperties properties;

    @Scheduled(fixedDelayString = "${chat.scheduler.room-cleanup.fixed-delay-ms}")
    public void cleanupClosedRooms() {
        int cleaned = chatRoomCleanupUseCase.cleanupClosedRooms(properties.batchSize());
        if (cleaned > 0) {
            log.info("[chatroom] closed rooms cleaned. count={}", cleaned);
        }
    }
}
