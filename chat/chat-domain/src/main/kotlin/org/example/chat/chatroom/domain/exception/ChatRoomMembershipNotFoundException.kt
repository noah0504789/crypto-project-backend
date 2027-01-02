package org.example.chat.chatroom.domain.exception

import org.example.common.exception.ResourceNotFoundException

class ChatRoomMembershipNotFoundException(roomId: String?, userId: String?) :
    ResourceNotFoundException("Membership not found for roomId=$roomId, userId=$userId")
