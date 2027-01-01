package org.example.chat.chatmessage.application.service

import org.example.chat.chatmessage.application.port.`in`.ChatMessageQueryUseCase
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.application.port.`in`.ChatRoomQueryUseCase
import org.springframework.stereotype.Service

@Service
class ChatMessageQueryService(
    private val cache: ChatMessageCachePort,
    private val queryRepairService: ChatMessageQueryRepairService,
    private val chatRoomQueryUseCase: ChatRoomQueryUseCase,
) : ChatMessageQueryUseCase {

    override fun listMessages(query: ListChatMessagesQuery): List<ChatMessage> {
        chatRoomQueryUseCase.getRoom(query.roomId).validateMember(query.myUserId)

        val cached = if (query.hasNoCursor()) {
            cache.listLatestMessages(query.roomId, query.limit)
        } else {
            cache.listMessagesBefore(query.roomId, query.lastMsgId!!, query.cursorCreatedAtMs(), query.limit)
        }
        // 모자라면 원래 그만큼뿐인지 캐시에서 빠진 것인지 알 수 없어 MongoDB 까지 확인한다.
        if (cached.size >= query.limit) {
            return cached
        }

        return if (query.hasNoCursor()) {
            queryRepairService.repairLatest(query.roomId, query.limit)
        } else {
            queryRepairService.repairPrev(query)
        }
    }
}
