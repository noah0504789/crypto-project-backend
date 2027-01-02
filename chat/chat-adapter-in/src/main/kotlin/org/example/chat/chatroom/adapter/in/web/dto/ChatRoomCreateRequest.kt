package org.example.chat.chatroom.adapter.`in`.web.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand
import org.example.chat.chatroom.application.validation.UniqueChatRoomTitle
import org.example.chat.chatroom.domain.model.ChatRoomCategory

// 빠진 필드는 null 로 받아 검증 애너테이션이 필드별 오류로 응답하게 한다.
@JvmRecord
data class ChatRoomCreateRequest(
    @field:UniqueChatRoomTitle
    @field:NotBlank
    @field:Size(max = 100)
    val title: String?,

    @field:NotBlank
    @field:Size(max = 2000)
    val description: String?,

    @field:NotNull
    val category: ChatRoomCategory?,
) {

    fun toCommand(hostId: String): ChatRoomCreateCommand =
        ChatRoomCreateCommand(hostId, title!!, description!!, category!!)
}
