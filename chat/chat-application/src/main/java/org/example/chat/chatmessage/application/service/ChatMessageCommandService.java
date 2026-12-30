package org.example.chat.chatmessage.application.service;

import lombok.extern.slf4j.Slf4j;
import org.example.chat.chatmessage.application.event.ChatMessageEventList;
import org.example.chat.chatmessage.application.mapper.ChatMessagePayloadMapper;
import org.example.chat.chatmessage.application.port.in.ChatMessageCommandUseCase;
import org.example.chat.chatmessage.application.service.command.ChatMessageSaveCommand;
import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome;
import org.example.chat.chatmessage.application.service.result.ChatMessageSaveResult;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.time.Clock;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.common.tx.AfterCommitExecutor;
import org.example.contract.chatmessage.ChatMessagePayload;
import org.example.contract.chatroom.MyChatRoomBadgePayload;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;

@Slf4j
@Service
public class ChatMessageCommandService implements ChatMessageCommandUseCase {

    private final ChatMessagePersistencePort chatMessagePersistencePort;
    private final ChatMessageCachePort chatMessageCachePort;
    private final ChatRoomPersistencePort chatRoomPersistencePort;
    private final OutboxEventListPublishPort outboxEventListPublishPort;
    private final Clock clock;
    private final TransactionTemplate newTransaction;

    public ChatMessageCommandService(
            ChatMessagePersistencePort chatMessagePersistencePort,
            ChatMessageCachePort chatMessageCachePort,
            ChatRoomPersistencePort chatRoomPersistencePort,
            OutboxEventListPublishPort outboxEventListPublishPort,
            Clock clock,
            @Qualifier("chatMongoRequiresNewTransactionTemplate") TransactionTemplate newTransaction
    ) {
        this.chatMessagePersistencePort = chatMessagePersistencePort;
        this.chatMessageCachePort = chatMessageCachePort;
        this.chatRoomPersistencePort = chatRoomPersistencePort;
        this.outboxEventListPublishPort = outboxEventListPublishPort;
        this.clock = clock;
        this.newTransaction = newTransaction;
    }

    // 여러 요청이 같은 일시 장애를 만나도 재시도가 한꺼번에 몰리지 않도록 대기 시간을 흩는다.
    // 재시도는 트랜잭션 바깥이라 커밋 실패(TransactionSystemException)도 새 트랜잭션으로 다시 시도한다.
    @Retryable(
            retryFor = {TemporaryOutboxPersistenceException.class, TransactionSystemException.class},
            maxAttemptsExpression = "${chat.retry.max-attempts}",
            backoff = @Backoff(
                    delayExpression = "${chat.retry.backoff-delay-ms}",
                    multiplierExpression = "${chat.retry.backoff-multiplier}",
                    random = true)
    )
    @Transactional("chatMongoTransactionManager")
    public ChatMessageSaveResult save(ChatMessageSaveCommand command) {
        ChatRoom chatRoom = chatRoomPersistencePort.findById(command.roomId())
                .orElseThrow(() -> new ChatRoomNotFoundException(command.roomId()));

        chatRoom.validateWritable(command.writerId());

        ChatMessage message = ChatMessage.create(
                command.messageId(),
                command.roomId(),
                command.writerId(),
                command.content(),
                clock.nowLocalDateTime()
        );

        Set<String> memberIds = chatRoom.getMemberIds();

        publishPersistEvent(message, memberIds, command.clientMessageId());
        saveCacheSafely(message);

        return ChatMessageSaveResult.from(message);
    }

    @Retryable(
            retryFor = TemporaryChatPersistenceException.class,
            maxAttemptsExpression = "${chat.retry.max-attempts}",
            backoff = @Backoff(
                    delayExpression = "${chat.retry.backoff-delay-ms}",
                    multiplierExpression = "${chat.retry.backoff-multiplier}")
    )
    @Transactional("chatMongoTransactionManager")
    public ChatMessageDeleteOutcome hardDelete(String messageId, String roomId) {
        // 본문이 아직 없어도 삭제 표식을 남겨 뒤늦은 저장을 막는다. 같은 ID 에서는 삭제가 저장보다 우선한다.
        ChatMessageDeleteOutcome outcome = chatMessagePersistencePort.markDeleted(messageId, roomId);

        if (outcome == ChatMessageDeleteOutcome.DELETED) {
            chatRoomPersistencePort.decrementMessageCount(roomId);
        } else {
            log.info("[chat message] hardDelete marked without count change. outcome={}, messageId={}, roomId={}", outcome, messageId, roomId);
        }

        long fallbackMsgCreatedAtMs = chatMessagePersistencePort.findLatestMessageExcluding(roomId, messageId)
                .map(ChatMessage::createdAtEpochMillis)
                .orElse(0L);

        // Mongo 에 본문이 없어도 캐시에는 저장 요청이 먼저 반영돼 있을 수 있어 항상 지운다.
        hardDeleteCacheSafely(messageId, roomId, fallbackMsgCreatedAtMs);

        return outcome;
    }

    @Recover
    public ChatMessageSaveResult recoverSave(RuntimeException error, ChatMessageSaveCommand command) {
        throw error;
    }

    // 소진을 삼키면 게이트웨이가 성공으로 받아 다시 시도하지 않는다. 그대로 올려 UNAVAILABLE 로 알린다.
    @Recover
    public ChatMessageDeleteOutcome recover(
            TemporaryChatPersistenceException e,
            String messageId,
            String roomId
    ) {
        log.error(
                "[chat message] hardDelete retry exhausted. messageId={}, roomId={}, error={}",
                messageId,
                roomId,
                e.getMessage(),
                e
        );
        throw e;
    }

    private void publishPersistEvent(
            ChatMessage message,
            Set<String> memberIds,
            String clientMessageId
    ) {
        try {
            ChatMessagePayload chatMessagePayload = ChatMessagePayloadMapper.fromDomain(message);
            MyChatRoomBadgePayload myChatRoomBadgePayload = MyChatRoomBadgePayload.ofLastMessage(message.getRoomId(), memberIds, message.getContent(), message.createdAtInstant());

            ChatMessageEventList chatMessageEventList =
                    ChatMessageEventList.forSavedMessage(chatMessagePayload, myChatRoomBadgePayload, clientMessageId);

            outboxEventListPublishPort.publish(chatMessageEventList);
        } catch (TemporaryOutboxPersistenceException e) {
            throw e;
        } catch (Exception e) {
            throw new ChatMessagePersistException(
                    message,
                    "failed during chat message persist event publish. chatMessageId=" + message.getId(),
                    e
            );
        }
    }

    private void saveCacheSafely(ChatMessage message) {
        // outbox(영속 이벤트)가 커밋된 뒤에만 캐시에 반영한다. 커밋 전 캐싱 시 롤백되면 Mongo엔 없는데
        // 캐시엔 있는 유령 메시지가 생긴다. 커밋 후 캐시 실패는 채우기 이벤트로 다시 시도한다.
        AfterCommitExecutor.run(() -> {
            try {
                chatMessageCachePort.save(message);
            } catch (Exception e) {
                log.warn(
                        "[redis] chat message cache save failed after commit. chatMessageId={}, roomId={}",
                        message.getId(),
                        message.getRoomId(),
                        e
                );
                publishCacheRefillSafely(message);
            }
        });
    }


    // 메시지는 이미 저장이 확정됐으므로, 채우기 이벤트 기록까지 실패해도 요청을 실패로 돌리지 않는다.
    private void publishCacheRefillSafely(ChatMessage message) {
        try {
            ChatMessageEventList refill = ChatMessageEventList.forCacheRefill(ChatMessagePayloadMapper.fromDomain(message));
            newTransaction.executeWithoutResult(status -> outboxEventListPublishPort.publish(refill));
        } catch (Exception e) {
            log.error(
                    "[outbox] chat message cache refill publish failed. chatMessageId={}, roomId={}",
                    message.getId(),
                    message.getRoomId(),
                    e
            );
        }
    }

    private void hardDeleteCacheSafely(
            String messageId,
            String roomId,
            long fallbackMsgCreatedAtMs
    ) {
        // 삭제 표식이 커밋된 뒤에만 캐시에서 제거한다. 커밋 전 제거 시 롤백되면 Mongo엔 남았는데 캐시엔 없어
        // 조회 repair 로 되살아나는 불일치가 생긴다. 커밋 후 제거 실패는 로그만 남기고 repair/TTL 이 흡수한다.
        // 캐시도 삭제 표식을 남겨, 뒤늦게 도는 저장 요청의 커밋 후 캐시 반영이 메시지를 되살리지 못하게 한다.
        AfterCommitExecutor.run(() -> {
            try {
                chatMessageCachePort.hardDelete(messageId, roomId, fallbackMsgCreatedAtMs);
            } catch (Exception e) {
                log.warn(
                        "[redis] chat message hardDelete failed after commit. messageId={}, roomId={}, error={}",
                        messageId,
                        roomId,
                        e.getMessage(),
                        e
                );
            }
        });
    }
}
