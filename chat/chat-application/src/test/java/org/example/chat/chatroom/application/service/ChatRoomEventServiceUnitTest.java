package org.example.chat.chatroom.application.service;

import java.util.Optional;
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent;
import org.example.chat.chatroom.application.event.*;
import org.example.chat.chatroom.application.event.dlq.ChatRoomDlqEventList;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.exception.TemporaryChatCacheException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatRoomEventServiceUnitTest {

    @Mock
    private ChatRoomPersistencePort persistence;

    @Mock
    private ChatRoomCachePort cache;

    @Mock
    private DlqEventListPublishPort dlqEventListPublishPort;

    @InjectMocks
    private ChatRoomEventService sut;

    private static final String TX_ID = "tx-test";
    private static final String ROOM_ID = "room-1";
    private static final String HOST_ID = "host-1";
    private static final String MEMBER_ID = "member-1";
    private static final String TITLE = "title";
    private static final String ERROR_MESSAGE = "temporary error";

    private final ChatRoomCategory category = ChatRoomCategory.FREE;

    @Nested
    @DisplayName("handle - activity event")
    class HandleActivityEventTest {

        @Test
        @DisplayName("ChatRoomActiveEvent를 처리하면 멤버 활동 정보를 갱신한다")
        void handle_shouldActivateMembership_whenActiveEvent() {
            // given
            Long lastMsgSeq = 10L;
            Long lastMsgMs = 100L;

            ChatRoomActiveEvent event = new ChatRoomActiveEvent(
                    ROOM_ID,
                    MEMBER_ID,
                    lastMsgSeq,
                    lastMsgMs
            );

            given(persistence.findById(ROOM_ID)).willReturn(Optional.of(openRoom()));

            // when
            sut.handle(event, TX_ID);

            // then
            then(persistence)
                    .should()
                    .activateMembership(ROOM_ID, MEMBER_ID, lastMsgSeq);

            then(cache)
                    .shouldHaveNoInteractions();

            then(dlqEventListPublishPort)
                    .shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방이 닫혔으면 멤버십을 반영하지 않고 정상 처리로 끝낸다")
        void handle_shouldSkip_whenRoomClosed() {
            // given
            given(persistence.findById(ROOM_ID)).willReturn(Optional.empty());

            // when
            sut.handle(new ChatRoomActiveEvent(ROOM_ID, MEMBER_ID, 10L, 100L), TX_ID);

            // then
            then(persistence).should(never()).activateMembership(any(), any(), any());
            then(dlqEventListPublishPort).shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("recover - activity event")
    class RecoverActivityEventTest {

        @Test
        @DisplayName("ChatRoomActiveEvent 재시도 소진 시 active DLQ 이벤트를 발행한다")
        void recover_shouldPublishActiveDlqEvent() {
            // given
            TemporaryChatPersistenceException exception =
                    temporaryPersistenceException();

            ChatRoomActiveEvent event = new ChatRoomActiveEvent(
                    ROOM_ID,
                    MEMBER_ID,
                    10L,
                    100L
            );

            // when
            sut.recover(exception, event, TX_ID);

            // then
            then(dlqEventListPublishPort)
                    .should()
                    .publish(any(ChatRoomDlqEventList.class));

            then(persistence)
                    .shouldHaveNoInteractions();

            then(cache)
                    .shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("handle - cache events")
    class HandleCacheEventsTest {

        @Test
        @DisplayName("ChatRoomInfoCacheInvalidateEvent 를 처리하면 방 정보와 지정한 카테고리 인기방 캐시를 지운다")
        void handle_shouldInvalidateRoom_whenCacheInvalidateEvent() {
            // when
            sut.handle(new ChatRoomInfoCacheInvalidateEvent(ROOM_ID, Set.of(category)), TX_ID);

            // then
            then(cache)
                    .should()
                    .invalidateRoom(ROOM_ID, Set.of(category));

            then(dlqEventListPublishPort)
                    .shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("ChatRoomCacheDeleteEvent를 처리하면 캐시에서 채팅방을 삭제한다")
        void handle_shouldDeleteRoomFromCache_whenCacheDeleteEvent() {
            // given
            Set<String> memberIds = Set.of(HOST_ID, MEMBER_ID);

            ChatRoomCacheDeleteEvent event = new ChatRoomCacheDeleteEvent(
                    ROOM_ID,
                    category,
                    TITLE,
                    memberIds
            );

            // when
            sut.handle(event, TX_ID);

            // then
            then(cache)
                    .should()
                    .deleteRoom(
                            ROOM_ID,
                            category,
                            TITLE,
                            memberIds
                    );

            then(persistence)
                    .shouldHaveNoInteractions();

            then(dlqEventListPublishPort)
                    .shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("ChatRoomCacheActivityInvalidateEvent를 처리하면 멤버 활동 캐시를 무효화한다")
        void handle_shouldInvalidateMembershipActivity_whenCacheActivityInvalidateEvent() {
            // given
            ChatRoomMemberActivityCacheInvalidateEvent event =
                    new ChatRoomMemberActivityCacheInvalidateEvent(
                            ROOM_ID,
                            MEMBER_ID
                    );

            // when
            sut.handle(event, TX_ID);

            // then
            then(cache)
                    .should()
                    .invalidateMembershipActivity(ROOM_ID, MEMBER_ID);

            then(persistence)
                    .shouldHaveNoInteractions();

            then(dlqEventListPublishPort)
                    .shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("recover - cache events")
    class RecoverCacheEventsTest {

        @Test
        @DisplayName("ChatRoomCacheDeleteEvent 재시도 소진 시 cache delete DLQ 이벤트를 발행한다")
        void recover_shouldPublishCacheDeleteDlqEvent() {
            // given
            TemporaryChatCacheException exception =
                    temporaryCacheException();

            Set<String> memberIds = Set.of(HOST_ID, MEMBER_ID);

            ChatRoomCacheDeleteEvent event = new ChatRoomCacheDeleteEvent(
                    ROOM_ID,
                    category,
                    TITLE,
                    memberIds
            );

            // when
            sut.recover(exception, event, TX_ID);

            // then
            then(dlqEventListPublishPort)
                    .should()
                    .publish(any(ChatRoomDlqEventList.class));

            then(persistence)
                    .shouldHaveNoInteractions();

            then(cache)
                    .shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("ChatRoomMemberActivityCacheInvalidateEvent 재시도 소진 시 cache activity invalidate DLQ 이벤트를 발행한다")
        void recover_shouldPublishCacheActivityInvalidateDlqEvent() {
            // given
            TemporaryChatCacheException exception =
                    temporaryCacheException();

            ChatRoomMemberActivityCacheInvalidateEvent event =
                    new ChatRoomMemberActivityCacheInvalidateEvent(
                            ROOM_ID,
                            MEMBER_ID
                    );

            // when
            sut.recover(exception, event, TX_ID);

            // then
            then(dlqEventListPublishPort)
                    .should()
                    .publish(any(ChatRoomDlqEventList.class));

            then(persistence)
                    .shouldHaveNoInteractions();

            then(cache)
                    .shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("ChatRoomInfoCacheInvalidateEvent 재시도 소진 시 cache invalidate DLQ 이벤트를 발행한다")
        void recover_shouldPublishCacheInvalidateDlqEvent() {
            // given
            TemporaryChatCacheException exception =
                    temporaryCacheException();

            // when
            sut.recover(exception, new ChatRoomInfoCacheInvalidateEvent(ROOM_ID, Set.of(category)), TX_ID);

            // then
            then(dlqEventListPublishPort)
                    .should()
                    .publish(any(ChatRoomDlqEventList.class));

            then(cache)
                    .shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("DLQ 기록이 실패하면 소비자에게 예외를 전파한다(기록되지 않은 이벤트를 건너뛰지 않게)")
        void recover_shouldPropagateException_whenDlqPublishFails() {
            // given
            TemporaryChatCacheException exception =
                    temporaryCacheException();
            RuntimeException publishFailure = new RuntimeException("dlq publish failed");
            doThrow(publishFailure)
                    .when(dlqEventListPublishPort)
                    .publish(any(ChatRoomDlqEventList.class));

            // when & then
            assertThatThrownBy(() -> sut.recover(exception, new ChatRoomInfoCacheInvalidateEvent(ROOM_ID, Set.of(category)), TX_ID))
                    .isSameAs(publishFailure);
        }

        @Test
        @DisplayName("재시도 대상이 아닌 실패도 DLQ 에 기록한다")
        void recover_shouldPublishDlq_whenNonTemporaryFailure() {
            // when
            sut.recover(new IllegalStateException("bad payload"), new ChatRoomInfoCacheInvalidateEvent(ROOM_ID, Set.of(category)), TX_ID);

            // then
            then(dlqEventListPublishPort)
                    .should()
                    .publish(any(ChatRoomDlqEventList.class));
        }
    }

    private ChatRoom chatRoom() {
        return ChatRoom.rehydrate(
                ROOM_ID,
                HOST_ID,
                TITLE,
                "description",
                category,
                Set.of(HOST_ID),
                0L,
                LocalDateTime.of(2026, 7, 7, 12, 0)
        );
    }

    private TemporaryChatPersistenceException temporaryPersistenceException() {
        TemporaryChatPersistenceException exception =
                mock(TemporaryChatPersistenceException.class);

        given(exception.getMessage()).willReturn(ERROR_MESSAGE);

        return exception;
    }

    private TemporaryChatCacheException temporaryCacheException() {
        TemporaryChatCacheException exception =
                mock(TemporaryChatCacheException.class);

        given(exception.getMessage()).willReturn(ERROR_MESSAGE);

        return exception;
    }

    private ChatRoom openRoom() {
        return ChatRoom.create(ROOM_ID, HOST_ID, TITLE, "description", category, LocalDateTime.of(2026, 1, 1, 12, 0));
    }
}
