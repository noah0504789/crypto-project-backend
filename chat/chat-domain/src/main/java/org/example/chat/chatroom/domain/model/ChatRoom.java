package org.example.chat.chatroom.domain.model;

import lombok.*;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatroom.domain.exception.ChatRoomAccessDeniedException;
import org.example.chat.chatroom.domain.exception.ChatRoomHostMismatchException;
import org.example.chat.chatroom.domain.exception.ChatRoomMembershipNotFoundException;
import org.example.common.time.ServiceTimeConverter;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ChatRoom {

    private static final double MSG_COUNT_WEIGHT = 1.0;

    private String id;
    private String hostId;
    private String title;
    private String description;
    private ChatRoomCategory category;
    private Set<String> memberIds;
    private Long msgCnt;
    private Long lastMsgSeq;
    private String lastMsgId;
    private String lastMsgContent;
    private Instant lastMsgCreatedAt;
    private LocalDateTime createdAt;

    public static ChatRoom create(
            String id,
            String hostId,
            String title,
            String description,
            ChatRoomCategory category,
            LocalDateTime createdAt
    ) {
        return ChatRoom.builder()
                .id(id)
                .hostId(hostId)
                .title(title)
                .description(description)
                .category(category)
                .msgCnt(0L)
                .lastMsgSeq(0L)
                .memberIds(new HashSet<>(Set.of(hostId)))
                .createdAt(createdAt)
                .build();
    }

    public static ChatRoom rehydrate(String id, ChatRoomCategory category, LocalDateTime createdAt) {
        return ChatRoom.builder()
                .id(id)
                .msgCnt(0L)
                .lastMsgSeq(0L)
                .category(category)
                .createdAt(createdAt)
                .build();
    }

    public static ChatRoom rehydrate(
            String id,
            String hostId,
            String title,
            String description,
            ChatRoomCategory category,
            Set<String> memberIds,
            Long msgCnt,
            LocalDateTime createdAt
    ) {
        return rehydrate(id, hostId, title, description, category, memberIds, msgCnt, msgCnt, createdAt);
    }

    public static ChatRoom rehydrate(
            String id,
            String hostId,
            String title,
            String description,
            ChatRoomCategory category,
            Set<String> memberIds,
            Long msgCnt,
            Long lastMsgSeq,
            LocalDateTime createdAt
    ) {
        return ChatRoom.builder()
                .id(id)
                .hostId(hostId)
                .title(title)
                .description(description)
                .category(category)
                .memberIds(memberIds == null ? new HashSet<>() : new HashSet<>(memberIds))
                .msgCnt(msgCnt)
                .lastMsgSeq(lastMsgSeq == null ? defaultSequence(msgCnt) : lastMsgSeq)
                .createdAt(createdAt)
                .build();
    }

    public static ChatRoom rehydrateWithLatest(
            String id,
            String hostId,
            String title,
            String description,
            ChatRoomCategory category,
            Set<String> memberIds,
            Long msgCnt,
            String lastMsgId,
            String lastMsgContent,
            Instant lastMsgCreatedAt,
            LocalDateTime createdAt
    ) {
        return rehydrateWithLatest(
                id, hostId, title, description, category, memberIds, msgCnt, msgCnt,
                lastMsgId, lastMsgContent, lastMsgCreatedAt, createdAt
        );
    }

    public static ChatRoom rehydrateWithLatest(
            String id,
            String hostId,
            String title,
            String description,
            ChatRoomCategory category,
            Set<String> memberIds,
            Long msgCnt,
            Long lastMsgSeq,
            String lastMsgId,
            String lastMsgContent,
            Instant lastMsgCreatedAt,
            LocalDateTime createdAt
    ) {
        return ChatRoom.builder()
                .id(id)
                .hostId(hostId)
                .title(title)
                .description(description)
                .category(category)
                .memberIds(memberIds == null ? new HashSet<>() : new HashSet<>(memberIds))
                .msgCnt(msgCnt)
                .lastMsgSeq(lastMsgSeq == null ? defaultSequence(msgCnt) : lastMsgSeq)
                .lastMsgId(lastMsgId == null ? "" : lastMsgId)
                .lastMsgContent(lastMsgContent == null ? "" : lastMsgContent)
                .lastMsgCreatedAt(lastMsgCreatedAt)
                .createdAt(createdAt)
                .build();
    }

    public static ChatRoom rehydrateWithLatest(
            String id,
            String hostId,
            String title,
            String description,
            ChatRoomCategory category,
            Set<String> memberIds,
            Long msgCnt,
            ChatMessage latest,
            LocalDateTime createdAt
    ) {
        return rehydrateWithLatest(
                id, hostId, title, description, category, memberIds, msgCnt, msgCnt, latest, createdAt
        );
    }

    public static ChatRoom rehydrateWithLatest(
            String id,
            String hostId,
            String title,
            String description,
            ChatRoomCategory category,
            Set<String> memberIds,
            Long msgCnt,
            Long lastMsgSeq,
            ChatMessage latest,
            LocalDateTime createdAt
    ) {
        return rehydrateWithLatest(
                id,
                hostId,
                title,
                description,
                category,
                memberIds,
                msgCnt,
                lastMsgSeq,
                latest == null ? "" : latest.getId(),
                latest == null ? "" : latest.getContent(),
                latest == null ? null : latest.createdAtInstant(),
                createdAt
        );
    }

    public Double popularity() {
        long count = msgCnt == null ? 0L : msgCnt;
        return count * MSG_COUNT_WEIGHT;
    }

    public Set<String> getMemberIds() {
        return memberIds == null ? Set.of() : Collections.unmodifiableSet(memberIds);
    }

    public int memberCount() {
        return memberIds == null ? 0 : memberIds.size();
    }

    public long lastMsgCreatedAtMs() {
        return lastMsgCreatedAt == null ? 0L : lastMsgCreatedAt.toEpochMilli();
    }

    public Instant createdAtInstant() {
        return ServiceTimeConverter.toInstant(createdAt);
    }

    public void validateWritable(String writerId) {
        if (writerId == null || writerId.isBlank() || memberIds == null || !memberIds.contains(writerId)) {
            throw new ChatRoomMembershipNotFoundException(id, writerId);
        }
    }

    public void validateHost(String myUserId) {
        if (myUserId == null || myUserId.isBlank() || !Objects.equals(hostId, myUserId)) {
            throw new ChatRoomHostMismatchException(id, myUserId);
        }
    }

    public void validateMember(String myUserId) {
        if (myUserId == null || myUserId.isBlank() || memberIds == null || !memberIds.contains(myUserId)) {
            throw new ChatRoomAccessDeniedException(id, myUserId);
        }
    }

    public boolean addMember(String memberId) {
        if (memberIds.contains(memberId)) return false;

        memberIds.add(memberId);

        return true;
    }

    public boolean removeMember(String memberId) {
        if (!memberIds.contains(memberId)) return false;

        memberIds.remove(memberId);

        return true;
    }

    public boolean hasNoMembers() {
        return memberIds == null || memberIds.isEmpty();
    }

    public boolean isLastMember(String memberId) {
        return memberIds.size() == 1 && memberIds.contains(memberId);
    }

    public boolean hasUnread(Long lastReadSeq) {
        if (lastReadSeq == null) lastReadSeq = 0L;
        long lastSeq = lastMsgSeq == null ? (msgCnt == null ? 0L : msgCnt) : lastMsgSeq;

        return lastReadSeq < lastSeq;
    }

    private static long defaultSequence(Long msgCnt) {
        return msgCnt == null ? 0L : msgCnt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        ChatRoom that = (ChatRoom) o;

        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
