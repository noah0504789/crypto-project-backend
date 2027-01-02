package org.example.chat.chatroom.adapter.out.scheduler

import org.example.chat.chatroom.application.port.`in`.ChatRoomCleanupUseCase
import org.example.chat.chatroom.application.properties.ChatRoomCleanupProperties
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class ChatRoomCleanupScheduler(
    private val chatRoomCleanupUseCase: ChatRoomCleanupUseCase,
    private val properties: ChatRoomCleanupProperties,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "\${chat.scheduler.room-cleanup.cron}")
    fun cleanupClosedRooms() {
        val cleaned = chatRoomCleanupUseCase.cleanupClosedRooms(properties.batchSize)
        if (cleaned > 0) {
            log.info("[chatroom] closed rooms cleaned. count={}", cleaned)
        }
    }
}
