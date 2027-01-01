package org.example.chat.chatroom.application.service

import org.example.chat.chatroom.application.event.dlq.ChatRoomActiveDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheDeleteDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomInfoCacheInvalidateDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomMemberActivityCacheInvalidateDlqEvent
import org.example.chat.chatroom.application.port.`in`.ChatRoomDlqHandler
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.springframework.stereotype.Service

@Service
class ChatRoomDlqService(
    private val persistence: ChatRoomPersistencePort,
    private val cache: ChatRoomCachePort,
) : ChatRoomDlqHandler {

    // TODO: DLQ 실패 정책 (로그 + 알림)
    override fun handle(event: ChatRoomActiveDlqEvent) {
        if (persistence.findById(event.id).isEmpty) {
            return
        }

        persistence.activateMembership(event.id, event.memberId, event.lastMsgSeq)
    }

    override fun handle(event: ChatRoomCacheDeleteDlqEvent) {
        cache.deleteRoom(event.id, event.category, event.title, event.memberIds)
    }

    override fun handle(event: ChatRoomMemberActivityCacheInvalidateDlqEvent) {
        cache.invalidateMembershipActivity(event.id, event.memberId)
    }

    override fun handle(event: ChatRoomInfoCacheInvalidateDlqEvent) {
        cache.invalidateRoom(event.id, event.categories)
    }
}
