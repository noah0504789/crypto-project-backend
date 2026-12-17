package org.example.chat.chatroom.application.port.in;

import org.example.chat.chatroom.application.event.dlq.*;

public interface ChatRoomDlqHandler {

    void handle(ChatRoomActiveDlqEvent event);

    void handle(ChatRoomCacheDeleteDlqEvent event);

    void handle(ChatRoomMemberActivityCacheInvalidateDlqEvent event);

    void handle(ChatRoomInfoCacheInvalidateDlqEvent event);
}
