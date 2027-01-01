package org.example.chat.chatmessage.application.event

import org.example.chat.chatmessage.application.port.`in`.ChatMessageEventHandler
import org.example.common.event.HandleableEvent
import org.example.contract.chatmessage.ChatMessagePayload

/** 방 멤버 목록은 방 단위 projector에서 관리한다. */
@JvmRecord
data class ChatMessagePersistEvent(val payload: ChatMessagePayload) : HandleableEvent<ChatMessageEventHandler> {

    override fun handle(handler: ChatMessageEventHandler, txId: String) {
        handler.handle(this, txId)
    }
}
