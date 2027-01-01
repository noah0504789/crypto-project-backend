package org.example.websocket.gateway.chatroom.application.service

import org.example.websocket.gateway.chatroom.application.port.`in`.MyChatRoomBadgeSendUseCase
import org.example.websocket.gateway.chatroom.application.port.out.MyChatRoomBadgePort
import org.example.websocket.gateway.chatroom.application.service.command.MyChatRoomBadgeCommand
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Service
class MyChatRoomBadgeSendService(
    private val myChatRoomBadgePort: MyChatRoomBadgePort,
) : MyChatRoomBadgeSendUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    @Value("\${app.instance-id}")
    private var instanceId: String = ""

    override fun send(command: MyChatRoomBadgeCommand, txId: String) {
        if (myChatRoomBadgePort.send(command, txId)) {
            log.debug("[stomp] badge sent. txId={}, serverId={}", txId, instanceId)
            return
        }

        log.debug("[stomp] badge skipped (no targets). txId={}, serverId={}", txId, instanceId)
    }
}
