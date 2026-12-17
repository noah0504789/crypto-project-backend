package org.example.chat.chatroom.application.service;

import org.example.chat.chatroom.application.event.dlq.ChatRoomInfoCacheInvalidateDlqEvent;
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatroom.application.event.dlq.*;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.event.ChatRoomActiveEvent;
import org.example.chat.chatroom.application.event.ChatRoomMemberActivityCacheInvalidateEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent;
import org.example.chat.chatroom.application.port.in.ChatRoomEventHandler;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.exception.TemporaryChatCacheException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Set;

@Slf4j
@Retryable(
        retryFor = {
                TemporaryChatPersistenceException.class,
                TemporaryChatCacheException.class
        },
        maxAttemptsExpression = "${chat.retry.max-attempts}",
        backoff = @Backoff(
                    delayExpression = "${chat.retry.backoff-delay-ms}",
                    multiplierExpression = "${chat.retry.backoff-multiplier}")
)
@Service
@RequiredArgsConstructor
public class ChatRoomEventService implements ChatRoomEventHandler {

    private final ChatRoomPersistencePort persistence;
    private final ChatRoomCachePort cache;
    private final DlqEventListPublishPort dlqEventListPublishPort;

    public void handle(ChatRoomActiveEvent event, String txId) {
        // 닫힌 방의 늦은 읽음 이벤트는 반영할 곳이 없다. 반영하면 정리가 끝난 방에 멤버십이 다시 생긴다.
        if (persistence.findById(event.getId()).isEmpty()) {
            return;
        }
        persistence.activateMembership(event.getId(), event.getMemberId(), event.getLastMsgSeq());
    }

    public void handle(ChatRoomCacheDeleteEvent event, String txId) {
        cache.deleteRoom(
                event.getId(),
                event.getCategory(),
                event.getTitle(),
                event.getMemberids()
        );
    }

    public void handle(ChatRoomMemberActivityCacheInvalidateEvent event, String txId) {
        cache.invalidateMembershipActivity(
                event.getId(),
                event.getMemberId()
        );
    }

    public void handle(ChatRoomInfoCacheInvalidateEvent event, String txId) {
        cache.invalidateRoom(event.getId(), event.getCategories());
    }

    @Recover
    public void recover(
            RuntimeException e,
            ChatRoomActiveEvent event,
            String txId
    ) {
        String id = event.getId();
        String memberId = event.getMemberId();
        Long lastMsgSeq = event.getLastMsgSeq();
        Long lastMsgMs = event.getLastMsgMs();
        String errorMessage = e.getMessage();

        log.error(
                "[dlq] chatroom active retry exhausted. roomId={}, memberId={}, txId={}",
                id,
                memberId,
                txId,
                errorMessage,
                e
        );

        runRecover(
                "chatroom active recover",
                txId,
                e,
                () -> publishDlqEvent(
                        ChatRoomDlqEventList.of(new ChatRoomActiveDlqEvent(id, memberId, lastMsgSeq, lastMsgMs, errorMessage))
                ),
                id,
                memberId,
                lastMsgSeq,
                lastMsgMs
        );
    }

    @Recover
    public void recover(
            RuntimeException e,
            ChatRoomCacheDeleteEvent event,
            String txId
    ) {
        String id = event.getId();
        ChatRoomCategory category = event.getCategory();
        String title = event.getTitle();
        Set<String> memberIds = event.getMemberids();
        String errorMessage = e.getMessage();

        log.error(
                "[dlq] chatroom cache delete retry exhausted. roomId={}, txId={}",
                id,
                txId,
                errorMessage,
                e
        );

        runRecover(
                "chatroom cache delete recover",
                txId,
                e,
                () -> publishDlqEvent(
                        ChatRoomDlqEventList.of(new ChatRoomCacheDeleteDlqEvent(id, category, title, memberIds, errorMessage))
                ),
                id,
                category,
                title,
                memberIds
        );
    }

    @Recover
    public void recover(
            RuntimeException e,
            ChatRoomMemberActivityCacheInvalidateEvent event,
            String txId
    ) {
        String id = event.getId();
        String memberId = event.getMemberId();
        String errorMessage = e.getMessage();

        log.error(
                "[dlq] chatroom cache invalidate activity retry exhausted. roomId={}, memberId={}, txId={}",
                id,
                memberId,
                txId,
                errorMessage,
                e
        );

        runRecover(
                "chatroom cache invalidate activity recover",
                txId,
                e,
                () -> publishDlqEvent(
                        ChatRoomDlqEventList.of(new ChatRoomMemberActivityCacheInvalidateDlqEvent(
                                id,
                                memberId,
                                errorMessage
                        ))
                ),
                id,
                memberId
        );
    }

    @Recover
    public void recover(
            RuntimeException e,
            ChatRoomInfoCacheInvalidateEvent event,
            String txId
    ) {
        String id = event.getId();
        Set<ChatRoomCategory> categories = event.getCategories();
        String errorMessage = e.getMessage();

        log.error(
                "[dlq] chatroom cache invalidate retry exhausted. roomId={}, txId={}",
                id,
                txId,
                errorMessage,
                e
        );

        runRecover(
                "chatroom cache invalidate recover",
                txId,
                e,
                () -> publishDlqEvent(
                        ChatRoomDlqEventList.of(new ChatRoomInfoCacheInvalidateDlqEvent(id, categories, errorMessage))
                ),
                id,
                categories
        );
    }

    private void publishDlqEvent(ChatRoomDlqEventList eventList) {
        dlqEventListPublishPort.publish(eventList);
    }

    private void runRecover(
            String context,
            String txId,
            RuntimeException original,
            Runnable recoverAction,
            Object... details
    ) {
        try {
            recoverAction.run();
        } catch (RuntimeException recoverEx) {
            log.error(
                    "[recover-fallback] {} failed. txId={}, originalError={}, recoverError={}, details={}",
                    context,
                    txId,
                    original.getMessage(),
                    recoverEx.getMessage(),
                    Arrays.toString(details),
                    recoverEx
            );
            throw recoverEx;
        }
    }
}
