package org.example.chat.chatroom.application.port.`in`

import org.example.chat.chatroom.application.event.dlq.ChatRoomActiveDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomCacheDeleteDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomInfoCacheInvalidateDlqEvent
import org.example.chat.chatroom.application.event.dlq.ChatRoomMemberActivityCacheInvalidateDlqEvent

interface ChatRoomDlqHandler {

    fun handle(event: ChatRoomActiveDlqEvent)

    fun handle(event: ChatRoomCacheDeleteDlqEvent)

    fun handle(event: ChatRoomMemberActivityCacheInvalidateDlqEvent)

    fun handle(event: ChatRoomInfoCacheInvalidateDlqEvent)
}
