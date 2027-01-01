package org.example.notification.application.port.`in`

import org.example.notification.application.service.command.PriceAlertNotificationCreateCommand

interface PriceAlertNotificationCommandUseCase {
    fun create(command: PriceAlertNotificationCreateCommand)
}
