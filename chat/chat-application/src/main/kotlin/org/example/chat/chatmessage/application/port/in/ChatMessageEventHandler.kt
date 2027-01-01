package org.example.chat.chatmessage.application.port.`in`

import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent

interface ChatMessageEventHandler {

    fun handle(event: ChatMessagePersistEvent, txId: String)

    fun handleBatch(events: List<ChatMessagePersistEvent>, txId: String) {
        events.forEach { handle(it, txId) }
    }
}
