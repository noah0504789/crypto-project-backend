package org.example.chat.chatroom.application.port.`in`

import org.example.chat.chatroom.application.event.ChatRoomActiveEvent
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent
import org.example.chat.chatroom.application.event.ChatRoomMemberActivityCacheInvalidateEvent

interface ChatRoomEventHandler {

    fun handle(event: ChatRoomActiveEvent, txId: String)

    fun handle(event: ChatRoomCacheDeleteEvent, txId: String)

    fun handle(event: ChatRoomMemberActivityCacheInvalidateEvent, txId: String)

    fun handle(event: ChatRoomInfoCacheInvalidateEvent, txId: String)
}
