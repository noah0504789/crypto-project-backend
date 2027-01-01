package org.example.notification.application.port.`in`

import java.util.UUID

interface NotificationCommandUseCase {
    fun markAsRead(id: String, receiverId: UUID): Boolean
}
