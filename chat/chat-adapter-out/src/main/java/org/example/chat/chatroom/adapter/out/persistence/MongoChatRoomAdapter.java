package org.example.chat.chatroom.adapter.out.persistence;

import java.util.Set;
import java.util.HashSet;
import org.example.chat.chatroom.application.service.result.ChatRoomLeaveResult;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessage;
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessageRepository;
import org.example.chat.chatroom.application.service.result.ChatRoomMemberReadState;
import org.example.chat.chatroom.application.service.result.MyChatRoomState;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.chatroom.domain.exception.ChatRoomMembershipNotFoundException;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatroom.application.exception.DuplicateChatRoomTitleException;
import org.example.chat.exception.ChatPersistenceException;
import org.example.chat.infra.exception.MongoChatPersistenceExceptionTranslator;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class MongoChatRoomAdapter implements ChatRoomPersistencePort {

    private final MongoChatRoomRepository chatRoomRepository;
    private final MongoChatRoomMembershipRepository membershipRepository;
    private final MongoChatMessageRepository chatMessageRepository;

    @Override
    public Optional<ChatRoom> findById(String id) {
        return chatRoomRepository.findByIdAndDeletedFalse(new ObjectId(id)).map(MongoChatRoom::toDomain);
    }

    @Override
    public Optional<ChatRoom> findByIdWithLatestMessage(String id) {
        return findByIdWithLatestMessageFromPrimary(id);
    }

    @Override
    public List<ChatRoom> listByIdsWithLatestMessage(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }

        return attachLatestMessagesFromPrimary(
                chatRoomRepository.listByIdsAndDeletedFalse(ids.stream().map(ObjectId::new).toList())
        );
    }

    @Override
    public List<ChatRoom> listPopularRooms(ChatRoomCategory category, int limit) {
        List<MongoChatRoom> rooms = chatRoomRepository.listPopularRooms(category, 0, limit);

        return attachLatestMessagesFromPrimary(rooms);
    }

    @Override
    public List<ChatRoom> listPopularRoomsAfter(
            ChatRoomCategory category,
            String lastRoomId,
            Long lastPopularity,
            int limit
    ) {
        List<MongoChatRoom> rooms = chatRoomRepository.listPopularRoomsAfter(category, lastRoomId, lastPopularity, limit);

        return attachLatestMessagesFromSecondary(rooms);
    }

    @Override
    public List<ChatRoom> listRoomsForPopularityRecompute(ChatRoomCategory category) {
        return chatRoomRepository.listAllByCategory(category).stream()
                .map(MongoChatRoom::toDomain)
                .toList();
    }

    @Override
    public void updatePopularities(Map<String, Long> roomIdToPopularity) {
        chatRoomRepository.bulkUpdatePopularity(roomIdToPopularity);
    }

    @Override
    public List<MyChatRoomState> listMyRoomStates(String memberId) {
        List<MongoChatRoomMembership> memberships = membershipRepository.listMemberships(memberId);
        if (memberships.isEmpty()) {
            return List.of();
        }

        Map<ObjectId, MongoChatRoomMembership> membershipByRoomId = memberships.stream()
                .collect(Collectors.toMap(MongoChatRoomMembership::getRoomId, Function.identity()));

        List<MongoChatRoom> rooms = chatRoomRepository.listByIdsAndDeletedFalse(
                memberships.stream().map(MongoChatRoomMembership::getRoomId).toList()
        );

        return attachLatestMessagesFromPrimary(rooms).stream()
                .map(room -> {
                    MongoChatRoomMembership membership = membershipByRoomId.get(new ObjectId(room.getId()));
                    long lastMsgReadSeq = membership.getLastMsgReadSeq() == null
                            ? 0L
                            : membership.getLastMsgReadSeq();

                    return new MyChatRoomState(room, lastMsgReadSeq);
                })
                .toList();
    }

    @Override
    public boolean existsByTitle(String title) {
        return chatRoomRepository.existsByTitleAndDeletedFalse(title);
    }

    @Override
    public Long getLastReadSeq(String id, String memberId) {
        return membershipRepository.findById(MongoChatRoomMembership.generateId(id, memberId))
                .orElseThrow(()-> new ChatRoomMembershipNotFoundException(id, memberId))
                .getLastMsgReadSeq();
    }

    @Override
    public List<ChatRoomMemberReadState> listMemberReadStates(String id) {
        return membershipRepository.findAllByRoomId(new ObjectId(id))
                .stream()
                .map(membership -> new ChatRoomMemberReadState(
                        membership.getMemberId(),
                        membership.getLastMsgReadSeq() == null ? 0L : membership.getLastMsgReadSeq()
                ))
                .toList();
    }

    @Override
    public ChatRoom create(ChatRoom domain) {
        writeRoom("failed to create chat room. roomId=" + domain.getId(), () -> {
            chatRoomRepository.save(MongoChatRoom.fromDomain(domain));
            membershipRepository.advanceLastReadSeq(domain.getId(), domain.getHostId(), 0L);
        });

        return domain;
    }

    @Override
    public ChatRoom updateRoomAndReturn(String id, Map<String, Object> updates) {
        return writeRoom("failed to update chat room. roomId=" + id, () ->
                chatRoomRepository.updateRoomAndReturn(new ObjectId(id), updates)
                        .map(MongoChatRoom::toDomain)
                        .orElseThrow(() -> new ChatRoomNotFoundException(id))
        );
    }

    @Override
    public long updateMessageState(String id, int count, long lastMessageCreatedAtMs) {
        return chatRoomRepository.updateMessageState(
                        new ObjectId(id),
                        count,
                        Instant.ofEpochMilli(lastMessageCreatedAtMs)
                )
                .map(MongoChatRoom::getLastMsgSeq)
                .orElseThrow(() -> new ChatRoomNotFoundException(id));
    }

    @Override
    public void decrementMessageCount(String id) {
        chatRoomRepository.incrementRoomField(new ObjectId(id), "msgCnt", -1);
    }

    @Override
    public void activateMembership(String id, String memberId, Long lastMsgReadSeq) {
        membershipRepository.advanceLastReadSeq(id, memberId, lastMsgReadSeq);
    }

    @Override
    public boolean joinMembership(String id, String memberId) {
        return write("failed to join chat room. roomId=" + id + ", memberId=" + memberId,
                () -> chatRoomRepository.addMemberToOpenRoom(new ObjectId(id), memberId));
    }

    @Override
    public void deleteMembership(String id, String memberId) {
        write("failed to delete chat room membership. roomId=" + id + ", memberId=" + memberId,
                () -> membershipRepository.deleteByRoomIdAndMemberId(new ObjectId(id), memberId));
    }

    @Override
    public Optional<ChatRoomLeaveResult> leave(String id, String memberId) {
        return write("failed to leave chat room. roomId=" + id + ", memberId=" + memberId,
                () -> chatRoomRepository.removeMemberAndCloseIfEmpty(new ObjectId(id), memberId)
                        .map(room -> {
                            Set<String> before = new HashSet<>(room.getMemberIds() == null ? Set.of() : room.getMemberIds());
                            before.add(memberId);
                            return new ChatRoomLeaveResult(room.isDeleted(), room.getCategory(), room.getTitle(), before);
                        }));
    }

    @Override
    public boolean close(String id) {
        return write("failed to close chat room. roomId=" + id, () -> chatRoomRepository.close(new ObjectId(id)));
    }

    @Override
    public List<String> findRoomIdsPendingCleanup(int limit) {
        return chatRoomRepository.findIdsPendingCleanup(limit).stream()
                .map(ObjectId::toHexString)
                .toList();
    }

    @Override
    public void cleanupClosedRoom(String id) {
        write("failed to clean up closed chat room. roomId=" + id, () -> {
            ObjectId roomId = new ObjectId(id);
            chatMessageRepository.softDeleteByRoomId(roomId);
            membershipRepository.deleteByRoomId(roomId);
            chatRoomRepository.clearCleanupPending(roomId);
        });
    }

    private <T> T writeRoom(String message, Supplier<T> work) {
        try {
            return write(message, work);
        } catch (ChatPersistenceException e) {
            if (MongoChatPersistenceExceptionTranslator.isDuplicateKey(e)) {
                throw new DuplicateChatRoomTitleException(e);
            }
            throw e;
        }
    }

    private void writeRoom(String message, Runnable work) {
        writeRoom(message, () -> {
            work.run();
            return null;
        });
    }

    private void write(String message, Runnable work) {
        write(message, () -> {
            work.run();
            return null;
        });
    }

    /** 요청 안에서 바로 쓰므로 실패를 영속성 예외로 번역해 일시 장애를 구분한다. 방이 없는 경우는 그대로 올린다. */
    private <T> T write(String message, Supplier<T> work) {
        try {
            return work.get();
        } catch (ChatRoomNotFoundException | IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw MongoChatPersistenceExceptionTranslator.translate(message, e);
        }
    }

    private Optional<ChatRoom> findByIdWithLatestMessageFromPrimary(String id) {
        ObjectId roomId = new ObjectId(id);

        return chatRoomRepository.findByIdAndDeletedFalseFromPrimary(roomId)
                .map(room -> chatMessageRepository
                        .findLatestByRoomIdFromPrimary(roomId)
                        .map(latest -> room.toDomainWithLatest(
                                latest.getId().toHexString(),
                                latest.getContent(),
                                latest.getCreatedAt()
                        ))
                        .orElseGet(room::toDomainWithNoLatestMessage)
                );
    }

    private Optional<ChatRoom> findByIdWithLatestMessageFromSecondary(String id) {
        ObjectId roomId = new ObjectId(id);

        return chatRoomRepository.findByIdAndDeletedFalseFromSecondary(roomId)
                .map(room -> chatMessageRepository
                        .findLatestByRoomIdFromSecondary(roomId)
                        .map(latest -> room.toDomainWithLatest(
                                latest.getId().toHexString(),
                                latest.getContent(),
                                latest.getCreatedAt()
                        ))
                        .orElseGet(room::toDomainWithNoLatestMessage)
                );
    }

    private List<ChatRoom> attachLatestMessages(
            List<MongoChatRoom> rooms,
            Function<List<ObjectId>, List<MongoChatMessage>> latestMessageFinder
    ) {
        if (rooms == null || rooms.isEmpty()) {
            return List.of();
        }

        List<ObjectId> roomIds = rooms.stream()
                .map(MongoChatRoom::getId)
                .toList();

        Map<ObjectId, MongoChatMessage> latestMessageMap = latestMessageFinder.apply(roomIds)
                .stream()
                .collect(Collectors.toMap(
                        MongoChatMessage::getRoomId,
                        Function.identity()
                ));

        return rooms.stream()
                .map(room -> Optional.ofNullable(latestMessageMap.get(room.getId()))
                        .map(latest -> room.toDomainWithLatest(
                                latest.getId().toHexString(),
                                latest.getContent(),
                                latest.getCreatedAt()
                        ))
                        .orElseGet(room::toDomainWithNoLatestMessage)
                )
                .toList();
    }

    private List<ChatRoom> attachLatestMessagesFromPrimary(List<MongoChatRoom> rooms) {
        return attachLatestMessages(rooms, chatMessageRepository::listLatestMessagesByRoomIds);
    }

    private List<ChatRoom> attachLatestMessagesFromSecondary(List<MongoChatRoom> rooms) {
        return attachLatestMessages(rooms, chatMessageRepository::listLatestMessagesByRoomIdsFromSecondary);
    }
}
