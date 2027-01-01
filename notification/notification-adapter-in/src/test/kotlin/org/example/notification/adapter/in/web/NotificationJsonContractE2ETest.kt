package org.example.notification.adapter.`in`.web

import org.example.common.config.MessageConverterConfig
import org.example.common.enums.HttpHeaderKey
import org.example.common.test.config.TestBootApplication
import org.example.notification.application.port.`in`.NotificationCommandUseCase
import org.example.notification.application.port.`in`.NotificationQueryUseCase
import org.example.notification.application.service.query.ListNotificationInboxItemsQuery
import org.example.notification.application.service.result.NotificationInboxItem
import org.example.notification.domain.model.NotificationMessagePart
import org.example.notification.domain.model.NotificationType
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime
import java.util.UUID

@WebMvcTest(NotificationController::class)
@ContextConfiguration(classes = [TestBootApplication::class, MessageConverterConfig::class, NotificationController::class])
class NotificationJsonContractE2ETest(@Autowired private val mockMvc: MockMvc) {

    @MockitoBean
    private lateinit var queries: NotificationQueryUseCase

    @MockitoBean
    private lateinit var commands: NotificationCommandUseCase

    @Test
    @DisplayName("알림함 응답 JSON 의 필드와 날짜 형식을 유지하고, null 필드는 뺀다")
    fun writesInboxJson() {
        given(queries.listInboxItems(ListNotificationInboxItemsQuery.firstPage(USER_ID, 11))).willReturn(
            listOf(item("n1", "r1", null, null), item("n2", "r2", "https://link", DELIVERED_AT.plusMinutes(1))),
        )

        mockMvc.perform(get("/notifications/me").header(HttpHeaderKey.USER_ID_VALUE, USER_ID.toString()))
            .andExpect(status().isOk)
            .andExpect(
                content().json(
                    """{"hasNext":false,"items":[
                        {"id":"n1","recipientId":"r1","title":"제목","message":"본문",
                         "messageParts":[{"text":"본문","bold":true,"lineBreakAfter":false}],"read":false,
                         "deliveredAt":"2026-01-01T10:00","deliveredAtMs":1767229200000,"createdAt":"2026-01-01T09:59:30"},
                        {"id":"n2","recipientId":"r2","title":"제목","message":"본문",
                         "messageParts":[{"text":"본문","bold":true,"lineBreakAfter":false}],"read":true,
                         "readAt":"2026-01-01T10:01","deliveredAt":"2026-01-01T10:00","deliveredAtMs":1767229200000,
                         "createdAt":"2026-01-01T09:59:30","link":"https://link"}]}""",
                    JsonCompareMode.STRICT,
                ),
            )
    }

    @Test
    @DisplayName("커서 값이 하나만 오면 첫 페이지를 조회한다")
    fun treatsPartialCursorAsFirstPage() {
        val firstPage = ListNotificationInboxItemsQuery.firstPage(USER_ID, 11)
        given(queries.listInboxItems(firstPage)).willReturn(listOf())

        mockMvc.perform(
            get("/notifications/me").header(HttpHeaderKey.USER_ID_VALUE, USER_ID.toString()).param("lastRecipientId", "r1"),
        ).andExpect(status().isOk)

        then(queries).should().listInboxItems(firstPage)
    }

    private fun item(id: String, recipientId: String, link: String?, readAt: LocalDateTime?): NotificationInboxItem =
        NotificationInboxItem(
            id, recipientId, NotificationType.PRICE_ALERT, "제목", "본문", listOf(NotificationMessagePart.bold("본문")),
            link, mapOf<String, Any>(), readAt != null, readAt, DELIVERED_AT, DELIVERED_AT.minusSeconds(30),
        )

    private companion object {
        val USER_ID: UUID = UUID(0, 1)
        val DELIVERED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 10, 0)
    }
}
