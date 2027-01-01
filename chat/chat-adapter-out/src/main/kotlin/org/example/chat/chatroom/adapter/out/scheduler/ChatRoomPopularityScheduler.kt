package org.example.chat.chatroom.adapter.out.scheduler

import org.example.chat.chatroom.application.port.`in`.PopularChatRoomRefreshUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 인기방 zset을 3시간마다 재계산한다. 실제 재구축 로직은 [PopularChatRoomRefreshUseCase]가 담당하고,
 * 이 컴포넌트는 트리거만 한다.
 */
@Component
class ChatRoomPopularityScheduler(private val popularChatRoomRefreshUseCase: PopularChatRoomRefreshUseCase) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "\${chat.scheduler.popularity-refresh.cron}")
    fun refreshPopularRooms() {
        log.info("[popularity] scheduled rebuild start")
        popularChatRoomRefreshUseCase.refresh()
        log.info("[popularity] scheduled rebuild done")
    }
}
