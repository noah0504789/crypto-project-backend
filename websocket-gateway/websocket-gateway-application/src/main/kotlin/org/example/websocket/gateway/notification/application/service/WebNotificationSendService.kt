package org.example.websocket.gateway.notification.application.service

import org.example.websocket.gateway.notification.application.port.`in`.WebNotificationSendUseCase
import org.example.websocket.gateway.notification.application.port.out.WebNotificationPort
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Service
class WebNotificationSendService(private val webNotificationPort: WebNotificationPort) : WebNotificationSendUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    @Value("\${app.instance-id}")
    private var instanceId: String = ""

    override fun send(command: WebNotificationCommand, txId: String) {
        if (webNotificationPort.send(command, txId)) {
            log.debug(
                "[stomp] notification sent. txId={}, receiverId={}, serverId={}",
                txId,
                command.receiverId,
                instanceId,
            )
            return
        }

        log.debug(
            "[stomp] notification skip. no local session. txId={}, receiverId={}, serverId={}",
            txId,
            command.receiverId,
            instanceId,
        )
    }
}
