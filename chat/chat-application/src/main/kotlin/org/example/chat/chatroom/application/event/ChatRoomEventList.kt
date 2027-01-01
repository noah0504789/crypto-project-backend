package org.example.chat.chatroom.application.event

import org.example.common.outbox.domain.event.AbstractOutboxEvent
import org.example.common.outbox.domain.event.AbstractOutboxEventList

class ChatRoomEventList private constructor() : AbstractOutboxEventList() {

    companion object {

        @JvmStatic
        fun of(vararg events: AbstractOutboxEvent): ChatRoomEventList = of(::ChatRoomEventList, *events)
    }
}
