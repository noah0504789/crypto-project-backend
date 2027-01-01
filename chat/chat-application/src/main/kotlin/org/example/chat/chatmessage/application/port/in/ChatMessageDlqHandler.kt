package org.example.chat.chatmessage.application.port.`in`

import org.example.chat.chatmessage.application.event.dlq.ChatMessageCacheRefillDlqEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessagePersistDlqEvent

interface ChatMessageDlqHandler {

    fun handle(event: ChatMessagePersistDlqEvent)

    fun handle(event: ChatMessageCacheRefillDlqEvent)
}
