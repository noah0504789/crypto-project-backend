package org.example.chat.chatroom.application.service.result

import org.example.chat.chatroom.domain.model.ChatRoomCategory

/**
 * 퇴장 원자 연산의 결과. closed 면 이 퇴장으로 마지막 참여자가 나가 방이 닫혔고(deleted=true, cleanupPending=true),
 * memberIdsBeforeLeave 는 방 전체 캐시를 지울 때 쓴다.
 */
@JvmRecord
data class ChatRoomLeaveResult(
    val closed: Boolean,
    val category: ChatRoomCategory,
    val title: String?,
    val memberIdsBeforeLeave: Set<String>,
)
