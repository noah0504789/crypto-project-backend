package org.example.chat.chatroom.application.service;

import org.example.chat.chatroom.domain.model.ChatRoom;
import java.time.LocalDateTime;
import java.util.Optional;
import org.example.chat.chatroom.application.event.dlq.ChatRoomInfoCacheInvalidateDlqEvent;
import org.example.chat.chatroom.application.event.dlq.*;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatRoomDlqServiceUnitTest {

    @Mock
    private ChatRoomPersistencePort persistence;

    @Mock
    private ChatRoomCachePort cache;

    @InjectMocks
    private ChatRoomDlqService sut;

    private static final String ROOM_ID = "room-1";
    private static final String HOST_ID = "host-1";
    private static final String MEMBER_ID = "member-1";
    private static final String TITLE = "title";
    private static final String ERROR_MESSAGE = "dlq error";

    private final ChatRoomCategory category = ChatRoomCategory.FREE;

    @Nested
    @DisplayName("handle ChatRoomActiveDlqEvent")
    class HandleActiveDlqEventTest {

        @Test
        @DisplayName("채팅방 멤버 활동 정보를 갱신한다")
        void handle_shouldActivateMembership_whenActiveDlqEvent() {
            // given
            Long lastMsgSeq = 10L;
            Long lastMsgMs = 100L;

            ChatRoomActiveDlqEvent event =
                    new ChatRoomActiveDlqEvent(
                            ROOM_ID,
                            MEMBER_ID,
                            lastMsgSeq,
                            lastMsgMs,
                            ERROR_MESSAGE
                    );

            given(persistence.findById(ROOM_ID)).willReturn(Optional.of(openRoom()));

            // when
            sut.handle(event);

            // then
            then(persistence)
                    .should()
                    .activateMembership(ROOM_ID, MEMBER_ID, lastMsgSeq);

            then(cache)
                    .shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방이 닫혔으면 멤버십을 반영하지 않는다")
        void handle_shouldSkip_whenRoomClosed() {
            // given
            given(persistence.findById(ROOM_ID)).willReturn(Optional.empty());

            // when
            sut.handle(new ChatRoomActiveDlqEvent(ROOM_ID, MEMBER_ID, 10L, 100L, ERROR_MESSAGE));

            // then
            then(persistence).should(never()).activateMembership(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("handle ChatRoomCacheDeleteDlqEvent")
    class HandleCacheDeleteDlqEventTest {

        @Test
        @DisplayName("캐시에서 채팅방을 삭제한다")
        void handle_shouldDeleteRoomFromCache_whenCacheDeleteDlqEvent() {
            // given
            Set<String> memberIds = Set.of(HOST_ID, MEMBER_ID);

            ChatRoomCacheDeleteDlqEvent event =
                    new ChatRoomCacheDeleteDlqEvent(
                            ROOM_ID,
                            category,
                            TITLE,
                            memberIds,
                            ERROR_MESSAGE
                    );

            // when
            sut.handle(event);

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
        }
    }

    @Nested
    @DisplayName("handle ChatRoomMemberActivityCacheInvalidateDlqEvent")
    class HandleCacheActivityInvalidateDlqEventTest {

        @Test
        @DisplayName("멤버 활동 캐시를 무효화한다")
        void handle_shouldInvalidateMembershipActivity_whenCacheActivityInvalidateDlqEvent() {
            // given
            ChatRoomMemberActivityCacheInvalidateDlqEvent event =
                    new ChatRoomMemberActivityCacheInvalidateDlqEvent(
                            ROOM_ID,
                            MEMBER_ID,
                            ERROR_MESSAGE
                    );

            // when
            sut.handle(event);

            // then
            then(cache)
                    .should()
                    .invalidateMembershipActivity(ROOM_ID, MEMBER_ID);

            then(persistence)
                    .shouldHaveNoInteractions();
        }
    }

    @Nested
    @DisplayName("handle ChatRoomInfoCacheInvalidateDlqEvent")
    class HandleCacheInvalidateDlqEventTest {

        @Test
        @DisplayName("방 정보와 지정한 카테고리 인기방 캐시를 지운다")
        void handle_shouldInvalidateRoom_whenCacheInvalidateDlqEvent() {
            // when
            sut.handle(new ChatRoomInfoCacheInvalidateDlqEvent(ROOM_ID, Set.of(ChatRoomCategory.FREE), ERROR_MESSAGE));

            // then
            then(cache)
                    .should()
                    .invalidateRoom(ROOM_ID, Set.of(ChatRoomCategory.FREE));
        }
    }

    private ChatRoom openRoom() {
        return ChatRoom.create(ROOM_ID, HOST_ID, TITLE, "description", category, LocalDateTime.of(2026, 1, 1, 12, 0));
    }
}
