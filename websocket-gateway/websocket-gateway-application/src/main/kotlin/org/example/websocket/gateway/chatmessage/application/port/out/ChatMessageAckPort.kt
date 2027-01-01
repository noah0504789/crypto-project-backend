package org.example.websocket.gateway.chatmessage.application.port.out

import org.example.websocket.gateway.chatmessage.application.service.result.ChatMessageAckResult

interface ChatMessageAckPort {

    fun success(userId: String, result: ChatMessageAckResult)

    fun failure(userId: String, clientMessageId: String, errorCode: String)
}
