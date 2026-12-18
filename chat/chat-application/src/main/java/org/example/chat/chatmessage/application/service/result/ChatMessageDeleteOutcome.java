package org.example.chat.chatmessage.application.service.result;

/** 보상 삭제가 같은 메시지 ID 에서 무엇을 만났는지. 방 집계는 {@link #DELETED} 일 때만 한 번 줄인다. */
public enum ChatMessageDeleteOutcome {

    /** 저장된 메시지를 처음 취소했다. */
    DELETED,

    /** 이미 취소된 메시지다(재시도·중복 삭제). */
    ALREADY_DELETED,

    /** 본문이 아직 없어 삭제 표식만 남겼다. 뒤늦은 저장은 이 표식 때문에 버려진다. */
    NOT_FOUND
}
