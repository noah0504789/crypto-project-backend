package org.example.chat.chatroom.domain.exception

import org.example.common.exception.ForbiddenException

class ChatRoomHostMismatchException(roomId: String?, myUserId: String?) :
    ForbiddenException("Not the host of roomId=$roomId, myUserId=$myUserId")
