package org.example.notification.application.service

import org.example.notification.application.port.`in`.NotificationCommandUseCase
import org.example.notification.application.port.out.NotificationPersistencePort
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class NotificationCommandService(
    private val notificationPersistencePort: NotificationPersistencePort,
) : NotificationCommandUseCase {

    override fun markAsRead(id: String, receiverId: UUID): Boolean =
        id.isNotBlank() && notificationPersistencePort.markAsRead(id, receiverId)
}
