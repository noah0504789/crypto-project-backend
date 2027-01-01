package org.example.chat.chatroom.application.event.dlq

import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.dlq.domain.event.AbstractDlqEventList

class ChatRoomDlqEventList private constructor() : AbstractDlqEventList() {

    companion object {

        @JvmStatic
        fun of(vararg events: AbstractDlqEvent): ChatRoomDlqEventList = of(::ChatRoomDlqEventList, *events)
    }
}
