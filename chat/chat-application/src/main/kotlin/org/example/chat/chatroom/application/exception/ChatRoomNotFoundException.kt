package org.example.chat.chatroom.application.exception

import org.example.common.exception.ResourceNotFoundException

class ChatRoomNotFoundException(id: String?) : ResourceNotFoundException("chatroom not found! roomId=$id")
