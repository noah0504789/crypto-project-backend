package org.example.chat.chatroom.adapter.`in`.web

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomCreateRequest
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomCursor
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomResponse
import org.example.chat.chatroom.adapter.`in`.web.dto.ChatRoomUpdateRequest
import org.example.chat.chatroom.adapter.`in`.web.dto.MyChatRoomCursor
import org.example.chat.chatroom.adapter.`in`.web.dto.MyChatRoomResponse
import org.example.chat.chatroom.application.port.`in`.ChatRoomCommandUseCase
import org.example.chat.chatroom.application.port.`in`.ChatRoomQueryUseCase
import org.example.chat.chatroom.application.service.command.ChatRoomActivityCommand
import org.example.chat.chatroom.application.service.query.GetMyChatRoomQuery
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.dto.CursorPage
import org.example.common.dto.CursorPages
import org.example.common.enums.HttpHeaderKey
import org.springframework.http.ResponseEntity
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

@RestController
@RequestMapping("\${api-path.chat.base}")
@Validated
class ChatRoomController(
    private val chatRoomQueryUseCase: ChatRoomQueryUseCase,
    private val chatRoomCommandUseCase: ChatRoomCommandUseCase,
) {

    @GetMapping("\${api-path.chat.rooms-popular}")
    fun popularChatRooms(
        @RequestParam("category") category: ChatRoomCategory,
        @RequestParam(value = "limit", defaultValue = "10") limit: Int,
        @ModelAttribute cursor: ChatRoomCursor,
    ): ResponseEntity<CursorPage<ChatRoomResponse>> {
        val limitPlus1 = limit + 1
        val query = if (cursor.isNull()) {
            ListPopularChatRoomsQuery.firstPage(category, limitPlus1)
        } else {
            ListPopularChatRoomsQuery.nextPage(category, cursor.lastRoomId, cursor.lastPopularity, limitPlus1)
        }
        val result = chatRoomQueryUseCase.listPopularRooms(query)

        return ResponseEntity.ok(CursorPages.from(result, limit) { ChatRoomResponse.fromDomain(it) })
    }

    @GetMapping("\${api-path.chat.rooms-me}")
    fun myChatRooms(
        @RequestParam(value = "limit", defaultValue = "10") limit: Int,
        @ModelAttribute cursor: MyChatRoomCursor,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
    ): ResponseEntity<CursorPage<MyChatRoomResponse>> {
        val limitPlus1 = limit + 1
        val query = if (cursor.isNull()) {
            ListMyChatRoomsQuery.firstPage(myUserId, limitPlus1)
        } else {
            ListMyChatRoomsQuery.nextPage(
                myUserId,
                cursor.lastRoomId,
                cursor.lastUnreadFlag,
                cursor.lastMsgCreatedAtMs,
                limitPlus1,
            )
        }
        val result = chatRoomQueryUseCase.listMyRooms(query)

        return ResponseEntity.ok(CursorPages.from(result, limit) { MyChatRoomResponse.from(it) })
    }

    @GetMapping("\${api-path.chat.room}")
    fun chatRoom(@PathVariable("roomId") roomId: String): ResponseEntity<ChatRoomResponse> =
        ResponseEntity.ok(ChatRoomResponse.fromDomain(chatRoomQueryUseCase.getRoom(roomId)))

    @GetMapping("\${api-path.chat.room-me}")
    fun myChatRoom(
        @PathVariable("roomId") roomId: String,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
    ): ResponseEntity<MyChatRoomResponse> {
        val summary = chatRoomQueryUseCase.getMyRoom(GetMyChatRoomQuery.of(roomId, myUserId))

        return ResponseEntity.ok(MyChatRoomResponse.from(summary))
    }

    @PostMapping("\${api-path.chat.room-members}")
    fun join(
        @PathVariable("roomId") roomId: String,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
    ): ResponseEntity<Void> {
        val isNewMember = chatRoomCommandUseCase.join(roomId, myUserId)

        return if (isNewMember) {
            ResponseEntity.created(URI.create("/chat/room/$roomId/member/$myUserId")).build()
        } else {
            ResponseEntity.noContent().build()
        }
    }

    @DeleteMapping("\${api-path.chat.room-members}")
    fun leave(
        @PathVariable("roomId") roomId: String,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
    ): ResponseEntity<Void> {
        chatRoomCommandUseCase.leave(roomId, myUserId)

        return ResponseEntity.noContent().build()
    }

    @PutMapping("\${api-path.chat.room-activity}")
    fun activity(
        @PathVariable("roomId") roomId: String,
        @RequestParam("lastMsgReadSeq") lastMsgReadSeq: Long,
        @RequestParam("lastMsgCreatedAtMs") lastMsgCreatedAtMs: Long,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
    ): ResponseEntity<Void> {
        chatRoomCommandUseCase.activity(
            ChatRoomActivityCommand(roomId, myUserId, lastMsgReadSeq, lastMsgCreatedAtMs),
        )

        return ResponseEntity.noContent().build()
    }

    @PostMapping("\${api-path.chat.room-create}")
    fun create(
        @RequestBody @Valid request: ChatRoomCreateRequest,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) hostId: String,
    ): ResponseEntity<Void> {
        chatRoomCommandUseCase.create(request.toCommand(hostId))

        return ResponseEntity.created(URI.create("/home")).build()
    }

    @PatchMapping("\${api-path.chat.room}")
    fun update(
        @PathVariable("roomId") @NotBlank roomId: String,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
        @RequestBody @Valid request: ChatRoomUpdateRequest,
    ): ResponseEntity<Void> {
        if (request.isEmpty()) {
            return ResponseEntity.badRequest().build()
        }

        chatRoomCommandUseCase.update(request.toCommand(roomId, myUserId))

        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("\${api-path.chat.room}")
    fun delete(
        @PathVariable("roomId") roomId: String,
        @RequestHeader(HttpHeaderKey.USER_ID_VALUE) myUserId: String,
    ): ResponseEntity<Void> {
        chatRoomCommandUseCase.delete(roomId, myUserId)

        return ResponseEntity.noContent().build()
    }
}
