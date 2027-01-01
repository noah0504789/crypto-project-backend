package org.example.websocket.gateway.notification.adapter.out.stomp

import org.example.common.enums.StompDestination
import org.example.websocket.gateway.notification.adapter.out.stomp.payload.StompWebNotificationPayload
import org.example.websocket.gateway.notification.application.port.out.WebNotificationPort
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand
import org.example.websocket.gateway.session.application.cache.LocalSessionCache
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.stereotype.Component

@Component
class StompWebNotificationAdapter(
    private val stompTemplate: SimpMessagingTemplate,
    private val localSessionCache: LocalSessionCache,
) : WebNotificationPort {

    private val log = LoggerFactory.getLogger(javaClass)

    @Value("\${app.instance-id}")
    private var instanceId: String = ""

    override fun send(command: WebNotificationCommand, txId: String): Boolean {
        val receiverId = command.receiverId

        if (!localSessionCache.hasUser(receiverId)) {
            log.debug(
                "[stomp] notification skip. no local session. txId={}, receiverId={}, serverId={}",
                txId,
                receiverId,
                instanceId,
            )
            return false
        }

        return sendToUser(
            receiverId,
            StompDestination.NOTIFICATION_QUEUE.destination(),
            StompWebNotificationPayload.from(command),
            txId,
        )
    }

    private fun sendToUser(
        receiverId: String,
        destination: String,
        payload: StompWebNotificationPayload,
        txId: String,
    ): Boolean =
        try {
            stompTemplate.convertAndSendToUser(receiverId, destination, payload)
            log.debug(
                "[stomp] notification sent. txId={}, receiverId={}, destination={}, serverId={}",
                txId,
                receiverId,
                destination,
                instanceId,
            )
            true
        } catch (e: Exception) {
            log.error(
                "[stomp] notification failed. txId={}, receiverId={}, destination={}, serverId={}",
                txId,
                receiverId,
                destination,
                instanceId,
                e,
            )
            false
        }
}
