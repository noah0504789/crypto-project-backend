package org.example.chat.chatmessage.adapter.out.persistence;

import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome;
import org.example.chat.chatmessage.application.service.result.ChatMessageStoredState;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.exception.InvalidResourceRequestException;
import org.example.chat.infra.exception.MongoChatPersistenceExceptionTranslator;
import org.example.common.time.Clock;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class MongoChatMessageAdapter implements ChatMessagePersistencePort {

    private final MongoChatMessageRepository repository;
    private final Clock clock;

    @Override
    public List<ChatMessage> listLatestMessages(String roomId, int limit) {
        return execute(
                "failed to list latest chat messages. roomId=" + roomId,
                () -> repository.listLatestMessages(objectId(roomId, "roomId"), limit)
                        .stream()
                        .map(MongoChatMessage::toDomain)
                        .toList()
        );
    }

    @Override
    public List<ChatMessage> listMessagesBefore(
            String roomId,
            String lastMsgId,
            Long lastCreatedAtMs,
            int limit
    ) {
        return execute(
                "failed to list previous chat messages. roomId=" + roomId + ", lastMsgId=" + lastMsgId,
                () -> repository.listMessagesBefore(
                                objectId(roomId, "roomId"),
                                objectId(lastMsgId, "lastMsgId"),
                                Instant.ofEpochMilli(lastCreatedAtMs),
                                limit
                        )
                        .stream()
                        .map(MongoChatMessage::toDomain)
                        .toList()
        );
    }

    @Override
    public ChatMessage save(ChatMessage domain) {
        Set<ObjectId> inserted;
        try {
            inserted = repository.insertIfAbsent(List.of(MongoChatMessage.fromDomain(domain)));
        } catch (Exception e) {
            throw MongoChatPersistenceExceptionTranslator.translateChatMessageSave(
                    domain,
            "failed to save chat message. messageId=" + domain.getId() + ", roomId=" + domain.getRoomId(),
                    e
            );
        }

        if (inserted.isEmpty()) {
            throw new DuplicateChatMessageException(
                    "chat message already exists or was cancelled. messageId=" + domain.getId(),
                    null
            );
        }
        return domain;
    }

    @Override
    public Set<String> saveAll(Set<ChatMessage> domains) {
        if (domains == null || domains.isEmpty()) {
            return Set.of();
        }

        try {
            domains.forEach(domain -> objectId(domain.getId(), "messageId"));
            List<MongoChatMessage> messages = domains.stream()
                    .map(MongoChatMessage::fromDomain)
                    .toList();

            return repository.insertIfAbsent(messages).stream()
                    .map(ObjectId::toHexString)
                    .collect(Collectors.toUnmodifiableSet());
        } catch (InvalidResourceRequestException e) {
            throw e;
        } catch (Exception e) {
            throw MongoChatPersistenceExceptionTranslator.translate(
                    "failed to save chat messages in batch. size=" + domains.size(),
                    e
            );
        }
    }

    @Override
    public ChatMessageDeleteOutcome markDeleted(String id, String roomId) {
        ObjectId messageId = objectId(id, "messageId");
        ObjectId room = objectId(roomId, "roomId");
        try {
            return repository.markDeleted(messageId, room, clock.now())
                    .map(before -> before.isDeleted() ? ChatMessageDeleteOutcome.ALREADY_DELETED : ChatMessageDeleteOutcome.DELETED)
                    .orElse(ChatMessageDeleteOutcome.NOT_FOUND);
        } catch (Exception e) {
            if (MongoChatPersistenceExceptionTranslator.isDuplicateKey(e)) {
                throw new InvalidResourceRequestException("chat message belongs to another room. messageId=" + id + ", roomId=" + roomId);
            }
            throw MongoChatPersistenceExceptionTranslator.translate("failed to mark chat message deleted. messageId=" + id, e);
        }
    }

    @Override
    public ChatMessageStoredState findStoredState(String id) {
        ObjectId messageId = objectId(id, "messageId");

        return execute(
                "failed to find chat message state. messageId=" + id,
                () -> repository.findById(messageId)
                        .map(message -> message.isDeleted() ? ChatMessageStoredState.DELETED : ChatMessageStoredState.STORED)
                        .orElse(ChatMessageStoredState.NOT_STORED)
        );
    }

    @Override
    public Optional<ChatMessage> findLatestMessageExcluding(String roomId, String id) {
        return execute(
                "failed to find latest excluding chat message. roomId=" + roomId + ", messageId=" + id,
                () -> repository.findLatestMessageExcluding(roomId, id)
                        .map(MongoChatMessage::toDomain)
        );
    }

    private ObjectId objectId(String value, String fieldName) {
        try {
            return new ObjectId(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidResourceRequestException("invalid ObjectId. field=" + fieldName + ", value=" + value);
        }
    }

    private <T> T execute(String message, Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (InvalidResourceRequestException e) {
            throw e;
        } catch (Exception e) {
            throw MongoChatPersistenceExceptionTranslator.translate(message, e);
        }
    }
}
