package org.example.chat.chatmessage.adapter.out.persistence;

import org.junit.jupiter.api.BeforeEach;
import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome;
import org.example.chat.chatmessage.application.service.result.ChatMessageDeletion;
import org.example.common.time.Clock;
import org.bson.types.ObjectId;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.exception.ChatPersistenceException;
import org.example.chat.exception.InvalidResourceRequestException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.time.ServiceTimeConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessResourceException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

import static org.mockito.ArgumentMatchers.anyList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MongoChatMessageAdapterUnitTest {

    @Mock
    private MongoChatMessageRepository repository;

    @Mock
    private Clock clock;

    private MongoChatMessageAdapter sut;

    @BeforeEach
    void setUp() {
        sut = new MongoChatMessageAdapter(repository, clock);
    }

    private final ObjectId roomId = new ObjectId("000000000000000000000001");

    private final ObjectId messageId1 = new ObjectId("100000000000000000000001");
    private final ObjectId messageId2 = new ObjectId("100000000000000000000002");
    private final ObjectId messageId3 = new ObjectId("100000000000000000000003");

    private final String ROOM_ID = roomId.toHexString();
    private final String MESSAGE_ID_1 = messageId1.toHexString();
    private final String MESSAGE_ID_2 = messageId2.toHexString();
    private final String MESSAGE_ID_3 = messageId3.toHexString();

    private final String WRITER_ID = "writer-1";
    private final String CONTENT_1 = "첫 번째 메시지";
    private final String CONTENT_2 = "두 번째 메시지";
    private final String CONTENT_3 = "세 번째 메시지";

    private final Instant time1 = Instant.parse("2026-01-01T01:00:00Z"); // KST 10:00
    private final Instant time2 = Instant.parse("2026-01-01T02:00:00Z"); // KST 11:00
    private final Instant time3 = Instant.parse("2026-01-01T03:00:00Z"); // KST 12:00

    private final LocalDateTime domainTime1 = ServiceTimeConverter.toLocalDateTime(time1);
    private final LocalDateTime domainTime2 = ServiceTimeConverter.toLocalDateTime(time2);
    private final LocalDateTime domainTime3 = ServiceTimeConverter.toLocalDateTime(time3);

    @Nested
    @DisplayName("listLatest")
    class ListLatestTest {

        @Test
        @DisplayName("방의 최신 메시지를 limit 만큼 조회해 도메인으로 바꾼다")
        void listLatest() {
            // given
            int limit = 2;

            MongoChatMessage latest = mongoMessage(messageId3, CONTENT_3, time3);
            MongoChatMessage second = mongoMessage(messageId2, CONTENT_2, time2);

            given(repository.listLatestMessages(eq(roomId), anyInt()))
                    .willReturn(List.of(latest, second));

            // when
            List<ChatMessage> result = sut.listLatestMessages(ROOM_ID, limit);

            // then
            assertThat(result)
                    .extracting(ChatMessage::getId)
                    .containsExactly(MESSAGE_ID_3, MESSAGE_ID_2);

            assertThat(result.get(0).getContent()).isEqualTo(CONTENT_3);
            assertThat(result.get(0).getCreatedAt()).isEqualTo(domainTime3);

            verify(repository).listLatestMessages(roomId, limit);
        }

        @Test
        @DisplayName("조회 결과가 없으면 빈 리스트를 반환한다")
        void listLatestEmpty() {
            // given
            given(repository.listLatestMessages(eq(roomId), anyInt()))
                    .willReturn(List.of());

            // when
            List<ChatMessage> result = sut.listLatestMessages(ROOM_ID, 10);

            // then
            assertThat(result).isEmpty();
            verify(repository).listLatestMessages(eq(roomId), anyInt());
        }

        @Test
        @DisplayName("잘못된 roomId이면 InvalidResourceRequestException을 던진다")
        void listLatestThrowsInvalidResourceRequestExceptionWhenRoomIdIsInvalid() {
            // when & then
            assertThatThrownBy(() -> sut.listLatestMessages("invalid-room-id", 10))
                    .isInstanceOf(InvalidResourceRequestException.class)
                    .hasMessageContaining("invalid ObjectId")
                    .hasMessageContaining("roomId");

            verify(repository, never()).listLatestMessages(any(), anyInt());
        }

        @Test
        @DisplayName("조회 중 일시적 저장소 예외가 발생하면 TemporaryChatPersistenceException으로 변환한다")
        void listLatestThrowsTemporaryChatPersistenceExceptionWhenTemporaryFailureOccurs() {
            // given
            TransientDataAccessResourceException exception =
                    new TransientDataAccessResourceException("temporary mongo failure");

            given(repository.listLatestMessages(eq(roomId), anyInt()))
                    .willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.listLatestMessages(ROOM_ID, 10))
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessageContaining("failed to list latest chat messages")
                    .hasCause(exception);

            verify(repository).listLatestMessages(eq(roomId), anyInt());
        }

        @Test
        @DisplayName("조회 중 일반 예외가 발생하면 ChatPersistenceException으로 변환한다")
        void listLatestThrowsChatPersistenceExceptionWhenUnexpectedFailureOccurs() {
            // given
            RuntimeException exception = new RuntimeException("unexpected mongo failure");

            given(repository.listLatestMessages(eq(roomId), anyInt()))
                    .willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.listLatestMessages(ROOM_ID, 10))
                    .isInstanceOf(ChatPersistenceException.class)
                    .isNotInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessageContaining("failed to list latest chat messages")
                    .hasCause(exception);

            verify(repository).listLatestMessages(eq(roomId), anyInt());
        }
    }

    @Nested
    @DisplayName("listPrev")
    class ListPrevTest {

        @Test
        @DisplayName("cursor 이전 메시지를 repository.listPrev로 조회한다")
        void listPrev() {
            // given
            long lastCreatedAtMillis = time3.toEpochMilli();
            int limit = 2;

            MongoChatMessage message2 = mongoMessage(messageId2, CONTENT_2, time2);
            MongoChatMessage message1 = mongoMessage(messageId1, CONTENT_1, time1);

            given(repository.listMessagesBefore(roomId, messageId3, time3, limit))
                    .willReturn(List.of(message2, message1));

            // when
            List<ChatMessage> result = sut.listMessagesBefore(
                    ROOM_ID,
                    MESSAGE_ID_3,
                    lastCreatedAtMillis,
                    limit
            );

            // then
            assertThat(result)
                    .extracting(ChatMessage::getId)
                    .containsExactly(MESSAGE_ID_2, MESSAGE_ID_1);

            assertThat(result.get(0).getCreatedAt()).isEqualTo(domainTime2);

            verify(repository).listMessagesBefore(roomId, messageId3, time3, limit);
        }

        @Test
        @DisplayName("cursor 이전 메시지가 없으면 빈 리스트를 반환한다")
        void listPrevEmpty() {
            // given
            given(repository.listMessagesBefore(roomId, messageId1, time1, 10))
                    .willReturn(List.of());

            // when
            List<ChatMessage> result = sut.listMessagesBefore(
                    ROOM_ID,
                    MESSAGE_ID_1,
                    time1.toEpochMilli(),
                    10
            );

            // then
            assertThat(result).isEmpty();
            verify(repository).listMessagesBefore(roomId, messageId1, time1, 10);
        }

        @Test
        @DisplayName("잘못된 roomId이면 InvalidResourceRequestException을 던진다")
        void listPrevThrowsInvalidResourceRequestExceptionWhenRoomIdIsInvalid() {
            // when & then
            assertThatThrownBy(() -> sut.listMessagesBefore(
                    "invalid-room-id",
                    MESSAGE_ID_3,
                    time3.toEpochMilli(),
                    10
            ))
                    .isInstanceOf(InvalidResourceRequestException.class)
                    .hasMessageContaining("invalid ObjectId")
                    .hasMessageContaining("roomId");

            verify(repository, never()).listMessagesBefore(any(), any(), any(), anyInt());
        }

        @Test
        @DisplayName("잘못된 lastId이면 InvalidResourceRequestException을 던진다")
        void listPrevThrowsInvalidResourceRequestExceptionWhenLastIdIsInvalid() {
            // when & then
            assertThatThrownBy(() -> sut.listMessagesBefore(
                    ROOM_ID,
                    "invalid-message-id",
                    time3.toEpochMilli(),
                    10
            ))
                    .isInstanceOf(InvalidResourceRequestException.class)
                    .hasMessageContaining("invalid ObjectId")
                    .hasMessageContaining("lastMsgId");

            verify(repository, never()).listMessagesBefore(any(), any(), any(), anyInt());
        }

        @Test
        @DisplayName("cursor 이전 메시지 조회 중 일시적 저장소 예외가 발생하면 TemporaryChatPersistenceException으로 변환한다")
        void listPrevThrowsTemporaryChatPersistenceExceptionWhenTemporaryFailureOccurs() {
            // given
            TransientDataAccessResourceException exception =
                    new TransientDataAccessResourceException("temporary mongo failure");

            given(repository.listMessagesBefore(roomId, messageId3, time3, 10))
                    .willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.listMessagesBefore(
                    ROOM_ID,
                    MESSAGE_ID_3,
                    time3.toEpochMilli(),
                    10
            ))
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessageContaining("failed to list previous chat messages")
                    .hasCause(exception);

            verify(repository).listMessagesBefore(roomId, messageId3, time3, 10);
        }
    }

    @Nested
    @DisplayName("save")
    class SaveTest {

        @Test
        @DisplayName("같은 _id 가 없을 때만 넣고, 넣었으면 원본 도메인을 반환한다")
        void save() {
            // given
            ChatMessage domain = chatMessage(MESSAGE_ID_1, domainTime1);
            given(repository.insertIfAbsent(anyList())).willReturn(Set.of(messageId1));

            // when
            ChatMessage result = sut.save(domain);

            // then
            assertThat(result).isSameAs(domain);

            ArgumentCaptor<List<MongoChatMessage>> captor = ArgumentCaptor.forClass(List.class);
            verify(repository).insertIfAbsent(captor.capture());

            MongoChatMessage saved = captor.getValue().get(0);

            assertThat(saved.getId()).isEqualTo(messageId1);
            assertThat(saved.getRoomId()).isEqualTo(roomId);
            assertThat(saved.getWriterId()).isEqualTo(WRITER_ID);
            assertThat(saved.getContent()).isEqualTo(CONTENT_1);
            assertThat(saved.getCreatedAt()).isEqualTo(time1);
            assertThat(saved.isDeleted()).isFalse();
        }

        @Test
        @DisplayName("이미 있거나 삭제 표식이 있어 넣지 못하면 DuplicateChatMessageException 이다")
        void saveThrowsDuplicateWhenNotInserted() {
            // given
            given(repository.insertIfAbsent(anyList())).willReturn(Set.of());

            // when & then
            assertThatThrownBy(() -> sut.save(chatMessage(MESSAGE_ID_1, domainTime1)))
                    .isInstanceOf(DuplicateChatMessageException.class)
                    .hasMessageContaining(MESSAGE_ID_1);
        }

        @Test
        @DisplayName("batch 저장은 실제로 넣은 ID 만 돌려준다")
        void saveAll_shouldReturnOnlyInsertedIds() {
            // given
            ChatMessage first = chatMessage(MESSAGE_ID_1, domainTime1);
            ChatMessage second = chatMessage(MESSAGE_ID_2, domainTime2);
            given(repository.insertIfAbsent(anyList())).willReturn(Set.of(messageId2));

            // when
            Set<String> insertedIds = sut.saveAll(Set.of(first, second));

            // then
            assertThat(insertedIds).containsExactly(MESSAGE_ID_2);
        }

        @Test
        @DisplayName("저장 중 일시적 저장소 예외가 발생하면 TemporaryChatPersistenceException으로 변환한다")
        void saveThrowsTemporaryChatPersistenceExceptionWhenTemporaryFailureOccurs() {
            // given
            ChatMessage domain = chatMessage(MESSAGE_ID_1, domainTime1);

            TransientDataAccessResourceException exception =
                    new TransientDataAccessResourceException("temporary mongo failure");

            given(repository.insertIfAbsent(anyList())).willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.save(domain))
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessageContaining("failed to save chat message")
                    .hasMessageContaining(MESSAGE_ID_1)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("저장 중 일반 예외가 발생하면 ChatMessagePersistException으로 변환한다")
        void saveThrowsChatMessagePersistExceptionWhenUnexpectedFailureOccurs() {
            // given
            ChatMessage domain = chatMessage(MESSAGE_ID_1, domainTime1);

            RuntimeException exception = new RuntimeException("unexpected mongo failure");

            given(repository.insertIfAbsent(anyList())).willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.save(domain))
                    .isInstanceOf(ChatMessagePersistException.class)
                    .hasMessageContaining("failed to save chat message")
                    .hasMessageContaining(MESSAGE_ID_1)
                    .hasCause(exception);
        }
    }

    @Nested
    @DisplayName("markDeleted")
    class MarkDeletedTest {

        @Test
        @DisplayName("바뀌기 전 문서로 결과를 판정한다 — 정상 메시지는 DELETED(생성 시각 포함), 이미 표식이면 ALREADY_DELETED, 없었으면 NOT_FOUND")
        void markDeletedOutcomes() {
            // given
            Instant now = Instant.parse("2026-01-01T05:00:00Z");
            given(clock.now()).willReturn(now);
            MongoChatMessage alive = mongoMessage(messageId1, CONTENT_1, time1);
            MongoChatMessage tombstone = MongoChatMessage.builder().id(messageId2).roomId(roomId).deleted(true).build();
            given(repository.markDeleted(messageId1, roomId, now)).willReturn(Optional.of(alive));
            given(repository.markDeleted(messageId2, roomId, now)).willReturn(Optional.of(tombstone));
            given(repository.markDeleted(messageId3, roomId, now)).willReturn(Optional.empty());

            // when & then
            assertThat(sut.markDeleted(MESSAGE_ID_1, ROOM_ID)).isEqualTo(new ChatMessageDeletion(ChatMessageDeleteOutcome.DELETED, time1.toEpochMilli()));
            assertThat(sut.markDeleted(MESSAGE_ID_2, ROOM_ID)).isEqualTo(ChatMessageDeletion.of(ChatMessageDeleteOutcome.ALREADY_DELETED));
            assertThat(sut.markDeleted(MESSAGE_ID_3, ROOM_ID)).isEqualTo(ChatMessageDeletion.of(ChatMessageDeleteOutcome.NOT_FOUND));
        }

        @Test
        @DisplayName("다른 방의 같은 ID 면(upsert 가 _id 중복) InvalidResourceRequestException 이다")
        void markDeletedRejectsOtherRoom() {
            // given
            given(repository.markDeleted(any(), any(), any())).willThrow(new DuplicateKeyException("duplicate _id"));

            // when & then
            assertThatThrownBy(() -> sut.markDeleted(MESSAGE_ID_1, ROOM_ID))
                    .isInstanceOf(InvalidResourceRequestException.class)
                    .hasMessageContaining("another room");
        }

        @Test
        @DisplayName("잘못된 messageId이면 InvalidResourceRequestException을 던진다")
        void markDeletedRejectsInvalidId() {
            // when & then
            assertThatThrownBy(() -> sut.markDeleted("invalid-message-id", ROOM_ID))
                    .isInstanceOf(InvalidResourceRequestException.class)
                    .hasMessageContaining("invalid ObjectId")
                    .hasMessageContaining("messageId");

            verify(repository, never()).markDeleted(any(), any(), any());
        }

        @Test
        @DisplayName("일시적 저장소 예외는 TemporaryChatPersistenceException 이다")
        void markDeletedTranslatesTemporaryFailure() {
            // given
            TransientDataAccessResourceException exception = new TransientDataAccessResourceException("temporary mongo failure");
            given(repository.markDeleted(any(), any(), any())).willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.markDeleted(MESSAGE_ID_1, ROOM_ID))
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasCause(exception);
        }
    }

    @Nested
    @DisplayName("findLatestExcluding")
    class FindLatestExcludingTest {

        @Test
        @DisplayName("지정 메시지를 제외한 최신 메시지를 도메인으로 변환해 반환한다")
        void findLatestExcluding() {
            // given
            MongoChatMessage latest = mongoMessage(messageId2, CONTENT_2, time2);

            given(repository.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1))
                    .willReturn(Optional.of(latest));

            // when
            Optional<ChatMessage> result = sut.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1);

            // then
            assertThat(result).isPresent();
            assertThat(result.orElseThrow().getId()).isEqualTo(MESSAGE_ID_2);
            assertThat(result.orElseThrow().getContent()).isEqualTo(CONTENT_2);
            assertThat(result.orElseThrow().getCreatedAt()).isEqualTo(domainTime2);

            verify(repository).findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1);
        }

        @Test
        @DisplayName("조회 결과가 없으면 Optional.empty를 반환한다")
        void findLatestExcludingEmpty() {
            // given
            given(repository.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1))
                    .willReturn(Optional.empty());

            // when
            Optional<ChatMessage> result = sut.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1);

            // then
            assertThat(result).isEmpty();
            verify(repository).findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1);
        }

        @Test
        @DisplayName("findLatestExcluding 중 일시적 저장소 예외가 발생하면 TemporaryChatPersistenceException으로 변환한다")
        void findLatestExcludingThrowsTemporaryChatPersistenceExceptionWhenTemporaryFailureOccurs() {
            // given
            TransientDataAccessResourceException exception =
                    new TransientDataAccessResourceException("temporary mongo failure");

            given(repository.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1))
                    .willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1))
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessageContaining("failed to find latest excluding chat message")
                    .hasCause(exception);

            verify(repository).findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1);
        }

        @Test
        @DisplayName("findLatestExcluding 중 일반 예외가 발생하면 ChatPersistenceException으로 변환한다")
        void findLatestExcludingThrowsChatPersistenceExceptionWhenUnexpectedFailureOccurs() {
            // given
            RuntimeException exception = new RuntimeException("unexpected mongo failure");

            given(repository.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1))
                    .willThrow(exception);

            // when & then
            assertThatThrownBy(() -> sut.findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1))
                    .isInstanceOf(ChatPersistenceException.class)
                    .isNotInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessageContaining("failed to find latest excluding chat message")
                    .hasCause(exception);

            verify(repository).findLatestMessageExcluding(ROOM_ID, MESSAGE_ID_1);
        }
    }

    private MongoChatMessage mongoMessage(ObjectId messageId, String content, Instant createdAt) {
        return MongoChatMessage.builder()
                .id(messageId)
                .roomId(roomId)
                .writerId(WRITER_ID)
                .content(content)
                .createdAt(createdAt)
                .deleted(false)
                .deletedAt(null)
                .build();
    }

    private ChatMessage chatMessage(String messageId, LocalDateTime createdAt) {
        return ChatMessage.create(messageId, ROOM_ID, WRITER_ID, "첫 번째 메시지", createdAt);
    }
}
