package org.example.chat.chatmessage.application.service

import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessageCacheRefillDlqEvent
import org.example.chat.chatmessage.application.event.dlq.ChatMessagePersistDlqEvent
import org.example.chat.chatmessage.application.port.`in`.ChatMessageDlqHandler
import org.springframework.stereotype.Service

@Service
class ChatMessageDlqService(
    private val eventService: ChatMessageEventService,
    private val cacheRefillService: ChatMessageCacheRefillService,
) : ChatMessageDlqHandler {

    override fun handle(event: ChatMessagePersistDlqEvent) {
        eventService.handle(ChatMessagePersistEvent(event.payload), event.sourceId)
    }

    override fun handle(event: ChatMessageCacheRefillDlqEvent) {
        cacheRefillService.refill(event.payload)
    }
}
