package org.example.chat.chatroom.application.port.in;

import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;

import java.util.List;

public interface PopularChatRoomRefreshUseCase {

    void refresh();

    /**
     * 카테고리 인기방 목록이 없을 때 MongoDB 에 저장된 인기도 순 상위 N개로 목록을 통째로 만들고, 그 방들을 돌려준다.
     * Redis 는 빈 목록을 저장하지 못해 "방이 없어 빈 목록"과 "유실된 목록"을 구분할 수 없으므로 MongoDB 를 기준으로 삼는다.
     */
    List<ChatRoom> rebuildIndex(ChatRoomCategory category);
}
