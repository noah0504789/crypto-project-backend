package org.example.websocket.gateway.chatmessage.application.service

import org.example.websocket.gateway.chatmessage.application.port.`in`.ChatMessageBroadcastUseCase
import org.example.websocket.gateway.chatmessage.application.port.out.ChatMessageBroadcastPort
import org.example.websocket.gateway.chatmessage.application.service.command.ChatMessageBroadcastCommand
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Service
class ChatMessageBroadcastService(
    private val chatMessageBroadcastPort: ChatMessageBroadcastPort,
) : ChatMessageBroadcastUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    @Value("\${app.instance-id}")
    private var instanceId: String = ""

    override fun broadcast(command: ChatMessageBroadcastCommand, txId: String) {
        if (chatMessageBroadcastPort.broadcast(command, txId)) {
            log.debug("[stomp] broadcast sent. txId={}, roomId={}, serverId={}", txId, command.roomId, instanceId)
            return
        }

        log.debug(
            "[stomp] skip. no local member session. txId={}, roomId={}, serverId={}",
            txId,
            command.roomId,
            instanceId,
        )
    }
}
