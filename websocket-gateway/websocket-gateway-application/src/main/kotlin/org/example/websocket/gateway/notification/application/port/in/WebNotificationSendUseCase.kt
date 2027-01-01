package org.example.websocket.gateway.notification.application.port.`in`

import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand

interface WebNotificationSendUseCase {

    fun send(command: WebNotificationCommand, txId: String)
}
