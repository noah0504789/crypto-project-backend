package org.example.chat.chatroom.domain.exception

import org.example.common.exception.ForbiddenException

class ChatRoomAccessDeniedException(roomId: String?, myUserId: String?) :
    ForbiddenException("Not a member of roomId=$roomId, myUserId=$myUserId")
