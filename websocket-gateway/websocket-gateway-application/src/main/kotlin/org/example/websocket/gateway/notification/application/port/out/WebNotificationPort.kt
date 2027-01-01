package org.example.websocket.gateway.notification.application.port.out

import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand

interface WebNotificationPort {

    fun send(command: WebNotificationCommand, txId: String): Boolean
}
