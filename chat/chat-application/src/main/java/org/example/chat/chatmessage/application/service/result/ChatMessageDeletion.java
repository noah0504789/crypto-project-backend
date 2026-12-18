package org.example.chat.chatmessage.application.service.result;

/**
 * 삭제 표식을 남긴 결과. 저장된 메시지를 처음 취소했으면 그 메시지의 생성 시각을 함께 돌려준다 —
 * 캐시가 생성 시각(점수)으로 본문 자리를 바로 찾아 지울 수 있다.
 */
public record ChatMessageDeletion(ChatMessageDeleteOutcome outcome, Long createdAtMs) {

    public static ChatMessageDeletion of(ChatMessageDeleteOutcome outcome) {
        return new ChatMessageDeletion(outcome, null);
    }
}
