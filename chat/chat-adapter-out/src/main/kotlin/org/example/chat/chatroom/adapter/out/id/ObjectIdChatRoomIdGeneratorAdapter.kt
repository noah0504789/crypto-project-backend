package org.example.chat.chatroom.adapter.out.id

import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort
import org.example.common.id.ObjectIdGenerator
import org.springframework.stereotype.Component

@Component
class ObjectIdChatRoomIdGeneratorAdapter(
    private val objectIdGenerator: ObjectIdGenerator,
) : ChatRoomIdGeneratorPort {

    override fun generate(): String = objectIdGenerator.generate()
}
