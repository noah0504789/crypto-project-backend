package org.example.chat.chatroom.application.exception;

import org.example.common.exception.ConflictException;

/** 요청 검증을 통과한 동시 요청이 같은 제목으로 저장될 때 Mongo 제목 unique 인덱스가 막는다. */
public class DuplicateChatRoomTitleException extends ConflictException {

    public DuplicateChatRoomTitleException(Throwable cause) {
        super("이 방 제목은 이미 사용중입니다.", cause);
    }
}
