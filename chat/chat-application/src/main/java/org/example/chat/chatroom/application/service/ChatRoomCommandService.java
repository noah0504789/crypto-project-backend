package org.example.chat.chatroom.application.service;

import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatroom.application.event.*;
import org.example.chat.chatroom.application.exception.ChatRoomEventPublishException;
import org.example.chat.chatroom.application.service.command.ChatRoomActivityCommand;
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand;
import org.example.chat.chatroom.application.port.in.ChatRoomCommandUseCase;
import org.example.chat.chatroom.application.port.in.ChatRoomQueryUseCase;
import org.example.chat.chatroom.application.port.in.PopularChatRoomRefreshUseCase;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand;
import org.example.chat.chatroom.application.event.payload.ChatRoomUpdatedPayload;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.time.Clock;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.common.tx.AfterCommitExecutor;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.OptionalLong;
import java.util.Set;

@Slf4j
@Service
public class ChatRoomCommandService implements ChatRoomCommandUseCase {

    private final ChatRoomCachePort cache;
    private final ChatRoomPersistencePort persistence;
    private final ChatRoomQueryUseCase chatRoomQueryUseCase;
    private final ChatRoomIdGeneratorPort idGenerator;
    private final OutboxEventListPublishPort outboxEventListPublishPort;
    private final Clock clock;
    private final TransactionTemplate newTransaction;
    private final PopularChatRoomRefreshUseCase popularChatRoomRefresh;

    public ChatRoomCommandService(
            ChatRoomCachePort cache,
            ChatRoomPersistencePort persistence,
            ChatRoomQueryUseCase chatRoomQueryUseCase,
            ChatRoomIdGeneratorPort idGenerator,
            OutboxEventListPublishPort outboxEventListPublishPort,
            Clock clock,
            @Qualifier("chatMongoRequiresNewTransactionTemplate") TransactionTemplate newTransaction,
            PopularChatRoomRefreshUseCase popularChatRoomRefresh
    ) {
        this.cache = cache;
        this.persistence = persistence;
        this.chatRoomQueryUseCase = chatRoomQueryUseCase;
        this.idGenerator = idGenerator;
        this.outboxEventListPublishPort = outboxEventListPublishPort;
        this.clock = clock;
        this.newTransaction = newTransaction;
        this.popularChatRoomRefresh = popularChatRoomRefresh;
    }

    @Override
    @Retryable(
            retryFor = TemporaryChatPersistenceException.class,
            maxAttemptsExpression = "${chat.retry.max-attempts}",
            backoff = @Backoff(
                    delayExpression = "${chat.retry.backoff-delay-ms}",
                    multiplierExpression = "${chat.retry.backoff-multiplier}")
    )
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
            addToPopularIndexSafely(domain.getId(), domain.getCategory(), domain.popularity());
            cacheActivitySafely(domain.getId(), domain.getHostId(), 0L, 0L);
        });
    }

    @Override
    public void update(ChatRoomUpdateCommand command) {
        String id = command.roomId();

        ChatRoom domain = persistence.findById(id)
                .orElseThrow(() -> new ChatRoomNotFoundException(id));
        domain.validateHost(command.myUserId());

        ChatRoomUpdatedPayload updatedPayload = command.toPayload();
        persistence.updateRoomAndReturn(id, updatedPayload.toUpdateMap());

        ChatRoomCategory oldCategory = domain.getCategory();
        ChatRoomCategory newCategory = updatedPayload.category();
        boolean categoryChanged = newCategory != null && newCategory != oldCategory;

        invalidateSafely(id, categoryChanged ? Set.of(oldCategory) : Set.of(), "chatroom update");
        if (categoryChanged) {
            addToPopularIndexSafely(id, newCategory, domain.popularity());
        }
    }

    @Override
    public boolean join(String id, String memberId) {
        ChatRoom domain = persistence.findById(id)
                .orElseThrow(() -> new ChatRoomNotFoundException(id));

        boolean isJoined = domain.addMember(memberId);

        if (!isJoined) {
            return false;
        }

        persistence.joinMembership(id, memberId);

        invalidateSafely(id, Set.of(), "chatroom join");

        return true;
    }

    @Override
    public void leave(String id, String memberId) {
        ChatRoom domain = chatRoomQueryUseCase.getRoom(id);

        OptionalLong remainingCount = cache.leaveMembership(id, memberId);
        if (remainingCount.isEmpty()) {
            return;
        }

        try {
            if (remainingCount.getAsLong() == 0) {
                delete(domain);
                return;
            }

            persistence.leaveMembership(id, memberId);
        } catch (RuntimeException e) {
            invalidateRoomInfoAfterLeaveFailure(id, e);
            throw e;
        }
    }

    private void invalidateRoomInfoAfterLeaveFailure(String roomId, RuntimeException leaveError) {
        try {
            cache.invalidateRoomInfo(roomId);
        } catch (RuntimeException invalidationError) {
            leaveError.addSuppressed(invalidationError);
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

        cacheDeleteSafely(id, category, title, memberIds);
    }

    private void publishChatRoomEvents(
            String roomId,
            ChatRoomEventList eventList,
            String context
    ) {
        publish(roomId, context, eventList);
    }

    private void publishCacheRepairEvents(
            String roomId,
            ChatRoomEventList eventList,
            String context
    ) {
        publish(roomId, context, eventList);
    }

    // 방 명령은 Mongo 쓰기가 이미 커밋됐거나(create 의 afterCommit) 트랜잭션 밖이라, 발행 기록은 항상 새 트랜잭션으로 커밋한다.
    private void publish(String roomId, String context, ChatRoomEventList eventList) {
        try {
            newTransaction.executeWithoutResult(status -> outboxEventListPublishPort.publish(eventList));
        } catch (TemporaryOutboxPersistenceException e) {
            throw e;
        } catch (Exception e) {
            throw new ChatRoomEventPublishException(roomId, context, e);
        }
    }

    // 쓰기 뒤 방 정보 캐시를 갱신하지 않고 지운다. 캐시는 최신이거나 없어야 하므로, 삭제가 실패하면 같은 삭제를 Outbox 로 재시도한다.
    private void invalidateSafely(String roomId, Set<ChatRoomCategory> categories, String context) {
        try {
            cache.invalidateRoom(roomId, categories);
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatroom invalidate failed. roomId={}, context={}",
                    roomId,
                    context,
                    e
            );

            publishCacheRepairEvents(
                    roomId,
                    ChatRoomEventList.of(
                            new ChatRoomInfoCacheInvalidateEvent(roomId, categories)
                    ),
                    context + " cache invalidate"
            );
        }
    }

    // 인기방 목록은 재계산이 통째로 만드는 순위 스냅샷이다. 목록이 없으면(빈 카테고리·유실) MongoDB 기준으로 통째로 만든다.
    // 실패해도 다음 재계산까지 목록에 없을 뿐 틀린 값이 남지 않으므로 로그만 남긴다.
    private void addToPopularIndexSafely(String roomId, ChatRoomCategory category, double popularity) {
        try {
            if (!cache.addToPopularIndex(roomId, category, popularity)) {
                popularChatRoomRefresh.rebuildIndex(category);
            }
        } catch (RuntimeException e) {
            log.warn(
                    "[cache] chatroom popular index add failed. roomId={}, category={}",
                    roomId,
                    category,
                    e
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

            publishCacheRepairEvents(
                    roomId,
                    ChatRoomEventList.of(
                            new ChatRoomMemberActivityCacheInvalidateEvent(roomId, memberId)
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

            publishCacheRepairEvents(
                    roomId,
                    ChatRoomEventList.of(
                            new ChatRoomCacheDeleteEvent(roomId, category, title, memberIds)
                    ),
                    "chatroom cache delete fallback"
            );
        }
    }
}
