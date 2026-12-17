package org.example.chat.chatroom.application.port.in;

import org.example.chat.chatroom.application.event.ChatRoomActiveEvent;
import org.example.chat.chatroom.application.event.ChatRoomMemberActivityCacheInvalidateEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent;
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent;

public interface ChatRoomEventHandler {

    void handle(ChatRoomActiveEvent event, String txId);

    void handle(ChatRoomCacheDeleteEvent event, String txId);

    void handle(ChatRoomMemberActivityCacheInvalidateEvent event, String txId);

    void handle(ChatRoomInfoCacheInvalidateEvent event, String txId);
}
