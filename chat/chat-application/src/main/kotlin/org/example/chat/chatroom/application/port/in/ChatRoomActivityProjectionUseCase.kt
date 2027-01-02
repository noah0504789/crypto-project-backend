package org.example.chat.chatroom.application.port.`in`

interface ChatRoomActivityProjectionUseCase {

    fun flush()

    fun reclaimStalled()
}
