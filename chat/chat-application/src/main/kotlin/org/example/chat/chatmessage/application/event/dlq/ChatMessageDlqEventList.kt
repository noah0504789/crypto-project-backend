package org.example.chat.chatmessage.application.event.dlq

import org.example.common.dlq.domain.event.AbstractDlqEvent
import org.example.common.dlq.domain.event.AbstractDlqEventList

class ChatMessageDlqEventList private constructor() : AbstractDlqEventList() {

    companion object {

        @JvmStatic
        fun of(vararg events: AbstractDlqEvent): ChatMessageDlqEventList = of(::ChatMessageDlqEventList, *events)
    }
}
