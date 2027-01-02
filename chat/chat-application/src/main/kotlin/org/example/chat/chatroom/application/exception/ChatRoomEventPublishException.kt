package org.example.chat.chatroom.application.exception

import org.example.common.exception.InfrastructureException

class ChatRoomEventPublishException(val roomId: String, val context: String, cause: Throwable?) :
    InfrastructureException("failed to publish chatroom event. context=$context, roomId=$roomId", cause)
