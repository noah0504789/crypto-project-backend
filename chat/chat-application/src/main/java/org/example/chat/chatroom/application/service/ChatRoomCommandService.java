package org.example.chat.chatroom.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatroom.application.event.*;
import org.example.chat.chatroom.application.exception.ChatRoomEventPublishException;
import org.example.chat.chatroom.application.service.command.ChatRoomActivityCommand;
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand;
import org.example.chat.chatroom.application.port.in.ChatRoomCommandUseCase;
import org.example.chat.chatroom.application.port.in.ChatRoomQueryUseCase;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand;
import org.example.chat.chatroom.application.event.payload.ChatRoomUpdatedPayload;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.common.time.Clock;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.common.tx.AfterCommitExecutor;
import org.example.common.tx.AfterRollbackExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.OptionalLong;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatRoomCommandService implements ChatRoomCommandUseCase {

    private final ChatRoomCachePort cache;
    private final ChatRoomPersistencePort persistence;
    private final ChatRoomQueryUseCase chatRoomQueryUseCase;
    private final ChatRoomIdGeneratorPort idGenerator;
    private final OutboxEventListPublishPort outboxEventListPublishPort;
    private final Clock clock;

    /**
     * 방과 방장 멤버십을 한 Mongo 트랜잭션으로 저장하고, 캐시는 커밋 뒤에 반영한다.
     * 방장 읽음 위치는 같은 트랜잭션에서 만들어 별도 활동 이벤트를 남기지 않는다.
     */
    @Override
    @Transactional("chatMongoTransactionManager")
    public void create(ChatRoomCreateCommand command) {
        ChatRoom domain = ChatRoom.create(
                idGenerator.generate(),
                command.hostId(),
                command.title(),
                command.description(),
                command.category(),
                clock.nowLocalDateTime()
        );

        persistence.create(domain);

        AfterCommitExecutor.run(() -> {
            cacheSaveSafely(domain);
            cacheActivitySafely(domain.getId(), domain.getHostId(), 0L, 0L);
        });
    }

    @Override
    @Transactional("chatMongoTransactionManager")
    public void update(ChatRoomUpdateCommand command) {
        String id = command.roomId();

        ChatRoom domain = persistence.findById(id)
                .orElseThrow(() -> new ChatRoomNotFoundException(id));
        domain.validateHost(command.myUserId());

        ChatRoomUpdatedPayload updatedPayload = command.toPayload();
        persistence.updateRoomAndReturn(id, updatedPayload.toUpdateMap());

        String oldTitle = domain.getTitle();

        AfterCommitExecutor.run(() -> cacheUpdateSafely(id, updatedPayload, oldTitle));
    }

    @Override
    @Transactional("chatMongoTransactionManager")
    public boolean join(String id, String memberId) {
        ChatRoom domain = persistence.findById(id)
                .orElseThrow(() -> new ChatRoomNotFoundException(id));

        boolean isJoined = domain.addMember(memberId);

        if (!isJoined) {
            return false;
        }

        persistence.joinMembership(id, memberId);

        AfterCommitExecutor.run(() -> cacheJoinSafely(id, memberId));

        return true;
    }

    /**
     * 마지막 멤버인지는 Redis 의 원자적 제거 결과(남은 수)로 판단한다(#337).
     * Redis 는 트랜잭션 밖이라, 뒤이은 Mongo 쓰기나 커밋이 실패하면 방 정보 캐시를 무효화한다.
     */
    @Override
    @Transactional("chatMongoTransactionManager")
    public void leave(String id, String memberId) {
        ChatRoom domain = chatRoomQueryUseCase.getRoom(id);

        OptionalLong remainingCount = cache.leaveMembership(id, memberId);
        if (remainingCount.isEmpty()) {
            return;
        }

        AfterRollbackExecutor.run(() -> invalidateRoomInfoAfterLeaveFailure(id));

        if (remainingCount.getAsLong() == 0) {
            delete(domain);
            return;
        }

        persistence.leaveMembership(id, memberId);
    }

    private void invalidateRoomInfoAfterLeaveFailure(String roomId) {
        try {
            cache.invalidateRoomInfo(roomId);
        } catch (RuntimeException e) {
            log.warn("[cache] chatroom info invalidate after leave failure failed. roomId={}", roomId, e);
        }
    }

    @Override
    public void activity(ChatRoomActivityCommand command) {
        String id = command.roomId();
        String memberId = command.memberId();
        Long lastMsgSeq = command.lastMsgReadSeq();
        Long lastMsgMs = command.lastMsgCreatedAtMs();

        publishChatRoomEvents(
                id,
                ChatRoomEventList.of(
                        new ChatRoomActiveEvent(id, memberId, lastMsgSeq, lastMsgMs)
                ),
                "chatroom activity"
        );

        cacheActivitySafely(id, memberId, lastMsgSeq, lastMsgMs);
    }

    @Override
    @Transactional("chatMongoTransactionManager")
    public void delete(String id, String myUserId) {
        ChatRoom domain = persistence.findById(id)
                .orElseThrow(() -> new ChatRoomNotFoundException(id));
        domain.validateHost(myUserId);

        delete(domain);
    }

    private void delete(ChatRoom domain) {
        String id = domain.getId();
        ChatRoomCategory category = domain.getCategory();
        String title = domain.getTitle();
        Set<String> memberIds = domain.getMemberIds();

        persistence.deleteById(id);

        AfterCommitExecutor.run(() -> cacheDeleteSafely(id, category, title, memberIds));
    }

    private void publishChatRoomEvents(
            String roomId,
            ChatRoomEventList eventList,
            String context
    ) {
        try {
            outboxEventListPublishPort.publish(eventList);
        } catch (TemporaryOutboxPersistenceException e) {
            throw e;
        } catch (Exception e) {
            throw new ChatRoomEventPublishException(roomId, context, e);
        }
    }

    private void cacheSaveSafely(ChatRoom domain) {
        try {
            cache.save(domain);
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatroom save failed. roomId={}",
                    domain.getId(),
                    e
            );

            publishChatRoomEvents(
                    domain.getId(),
                    ChatRoomEventList.of(
                            new ChatRoomCacheSaveEvent(domain.getId())
                    ),
                    "chatroom cache save fallback"
            );
        }
    }

    private void cacheUpdateSafely(
            String roomId,
            ChatRoomUpdatedPayload payload,
            String oldTitle
    ) {
        try {
            cache.updateRoom(roomId, payload.toUpdateMap(), oldTitle);
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatroom update failed. roomId={}",
                    roomId,
                    e
            );

            publishChatRoomEvents(
                    roomId,
                    ChatRoomEventList.of(
                            new ChatRoomCacheUpdateEvent(roomId, oldTitle)
                    ),
                    "chatroom cache update fallback"
            );
        }
    }

    private void cacheJoinSafely(String roomId, String memberId) {
        try {
            cache.joinMembership(roomId, memberId);
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatroom join failed. roomId={}, memberId={}",
                    roomId,
                    memberId,
                    e
            );

            publishChatRoomEvents(
                    roomId,
                    ChatRoomEventList.of(
                            new ChatRoomCacheInfoInvalidateEvent(roomId)
                    ),
                    "chatroom cache info invalidate"
            );
        }
    }

    private void cacheActivitySafely(
            String roomId,
            String memberId,
            Long lastMsgSeq,
            Long lastMsgMs
    ) {
        try {
            cache.updateLastReadSeq(roomId, memberId, lastMsgSeq);
            cache.updateActivityScore(roomId, memberId, lastMsgMs);
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatroom activity failed. roomId={}, memberId={}, lastMsgReadSeq={}, lastMsgCreatedAtMs={}",
                    roomId,
                    memberId,
                    lastMsgSeq,
                    lastMsgMs,
                    e
            );

            publishChatRoomEvents(
                    roomId,
                    ChatRoomEventList.of(
                            new ChatRoomCacheActivityInvalidateEvent(roomId, memberId)
                    ),
                    "chatroom cache activity invalidate"
            );
        }
    }

    private void cacheDeleteSafely(
            String roomId,
            ChatRoomCategory category,
            String title,
            Set<String> memberIds
    ) {
        try {
            cache.deleteRoom(roomId, category, title, memberIds);
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatroom delete failed. roomId={}",
                    roomId,
                    e
            );

            publishChatRoomEvents(
                    roomId,
                    ChatRoomEventList.of(
                            new ChatRoomCacheDeleteEvent(roomId, category, title, memberIds)
                    ),
                    "chatroom cache delete fallback"
            );
        }
    }
}
