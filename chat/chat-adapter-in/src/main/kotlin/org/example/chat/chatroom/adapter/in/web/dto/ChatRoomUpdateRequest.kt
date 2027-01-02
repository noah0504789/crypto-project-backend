package org.example.chat.chatroom.adapter.`in`.web.dto

import jakarta.validation.constraints.Size
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand
import org.example.chat.chatroom.application.validation.UniqueChatRoomTitle
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.validation.NotBlankIfPresent

@JvmRecord
data class ChatRoomUpdateRequest(
    @field:UniqueChatRoomTitle
    @field:NotBlankIfPresent
    @field:Size(max = 100)
    val title: String?,

    @field:NotBlankIfPresent
    @field:Size(max = 2000)
    val description: String?,

    val category: ChatRoomCategory?,
) {

    fun isEmpty(): Boolean = title == null && description == null && category == null

    fun toCommand(roomId: String, myUserId: String): ChatRoomUpdateCommand =
        ChatRoomUpdateCommand(roomId, myUserId, title, description, category)
}
