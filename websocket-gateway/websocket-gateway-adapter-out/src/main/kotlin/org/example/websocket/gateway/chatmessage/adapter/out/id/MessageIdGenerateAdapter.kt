package org.example.websocket.gateway.chatmessage.adapter.out.id

import org.example.common.id.ObjectIdGenerator
import org.example.websocket.gateway.chatmessage.application.port.out.MessageIdGeneratePort
import org.springframework.stereotype.Component

@Component
class MessageIdGenerateAdapter(private val objectIdGenerator: ObjectIdGenerator) : MessageIdGeneratePort {

    override fun generate(): String = objectIdGenerator.generate()
}
