package org.example.notification.adapter.`in`.web

import org.example.common.dto.CursorPage
import org.example.common.dto.CursorPages
import org.example.common.enums.HttpHeaderKey.USER_ID_VALUE
import org.example.notification.adapter.`in`.web.dto.NotificationCursor
import org.example.notification.adapter.`in`.web.dto.NotificationResponse
import org.example.notification.application.port.`in`.NotificationCommandUseCase
import org.example.notification.application.port.`in`.NotificationQueryUseCase
import org.example.notification.application.service.query.ListNotificationInboxItemsQuery
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
class NotificationController(
    private val notificationQueryUseCase: NotificationQueryUseCase,
    private val notificationCommandUseCase: NotificationCommandUseCase,
) {

    @GetMapping("\${api-path.notification.me}")
    fun myNotifications(
        @RequestHeader(USER_ID_VALUE) receiverId: UUID,
        @ModelAttribute cursor: NotificationCursor,
        @RequestParam(value = "limit", defaultValue = "10") limit: Int,
    ): ResponseEntity<CursorPage<NotificationResponse>> {
        val limitPlus1 = limit + 1
        val query = if (cursor.isNull()) {
            ListNotificationInboxItemsQuery.firstPage(receiverId, limitPlus1)
        } else {
            ListNotificationInboxItemsQuery.prevPage(
                receiverId,
                cursor.lastRecipientId,
                cursor.lastDeliveredAtMs,
                limitPlus1,
            )
        }

        val items = notificationQueryUseCase.listInboxItems(query)

        return ResponseEntity.ok(CursorPages.from(items, limit, NotificationResponse::from))
    }

    @PatchMapping("\${api-path.notification.read}")
    fun readNotification(
        @RequestHeader(USER_ID_VALUE) receiverId: UUID,
        @PathVariable notificationId: String,
    ): ResponseEntity<Void> {
        val marked = notificationCommandUseCase.markAsRead(notificationId, receiverId)

        return if (marked) ResponseEntity.noContent().build() else ResponseEntity.notFound().build()
    }
}
