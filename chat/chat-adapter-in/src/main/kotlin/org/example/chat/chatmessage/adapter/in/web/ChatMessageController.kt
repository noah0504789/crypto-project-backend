package org.example.chat.chatmessage.adapter.`in`.web

import org.example.chat.chatmessage.adapter.`in`.web.dto.ChatMessageCursor
import org.example.chat.chatmessage.adapter.`in`.web.dto.ChatMessageResponse
import org.example.chat.chatmessage.application.port.`in`.ChatMessageQueryUseCase
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery
import org.example.common.dto.CursorPage
import org.example.common.dto.CursorPages
import org.example.common.enums.HttpHeaderKey
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("\${api-path.chat.base}")
class ChatMessageController(private val chatMessageQueryUseCase: ChatMessageQueryUseCase) {

    @GetMapping("\${api-path.chat.room-messages}")
    fun cursorRecentChatMessages(
        @PathVariable("roomId") roomId: String,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
        @ModelAttribute cursor: ChatMessageCursor,
        @RequestParam(value = "limit", defaultValue = "20") limit: Int,
    ): ResponseEntity<CursorPage<ChatMessageResponse>> {
        val limitPlus1 = limit + 1
        val query = if (cursor.isNull()) {
            ListChatMessagesQuery.firstPage(roomId, myUserId, limitPlus1)
        } else {
            ListChatMessagesQuery.prevPage(roomId, myUserId, cursor.lastMsgId, cursor.lastCreatedAtMs, limitPlus1)
        }
        val result = chatMessageQueryUseCase.listMessages(query)

        return ResponseEntity.ok(CursorPages.from(result, limit) { ChatMessageResponse.fromDomain(it) })
    }
}
