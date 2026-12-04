package org.example.chat.chatroom.application.port.in;

import org.example.chat.chatroom.application.event.dlq.*;

public interface ChatRoomDlqHandler {

    void handle(ChatRoomActiveDlqEvent event);

    void handle(ChatRoomCacheSaveDlqEvent event);

    void handle(ChatRoomCacheUpdateDlqEvent event);

    void handle(ChatRoomCacheDeleteDlqEvent event);

    void handle(ChatRoomCacheActivityInvalidateDlqEvent event);

    void handle(ChatRoomCacheInfoInvalidateDlqEvent event);
}
