package org.example.chat.chatroom.application.service;

import org.example.chat.chatroom.application.service.result.ChatRoomLeaveResult;
import org.example.chat.chatroom.application.port.in.PopularChatRoomRefreshUseCase;
import org.example.chat.chatroom.application.event.ChatRoomInfoCacheInvalidateEvent;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.example.chat.chatroom.application.event.ChatRoomActiveEvent;
import org.example.chat.chatroom.application.event.ChatRoomMemberActivityCacheInvalidateEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent;
import org.example.chat.chatroom.application.event.ChatRoomEventList;
import org.example.chat.chatroom.application.exception.ChatRoomEventPublishException;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.service.command.ChatRoomActivityCommand;
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand;
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand;
import org.example.chat.chatroom.domain.exception.ChatRoomHostMismatchException;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.AfterEach;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class ChatRoomCommandServiceUnitTest {

    @Mock
    private ChatRoomCachePort cache;

    @Mock
    private ChatRoomPersistencePort persistence;

    @Mock
    private ChatRoomIdGeneratorPort idGenerator;

    @Mock
    private OutboxEventListPublishPort outboxEventListPublishPort;

    @Mock
    private Clock clock;

    @Mock
    private PopularChatRoomRefreshUseCase popularChatRoomRefresh;

    private ChatRoomCommandService sut;

    private final ChatRoomCategory category = ChatRoomCategory.FREE;
    private final String id = "id";
    private final String hostId = "host1";
    private final String memberId = "member1";
    private final Long lastMsgSeq = 10L;
    private final Long lastMsgMs = 100L;
    private final String oldTitle = "old-title";
    private final String newTitle = "new-title";
    private final LocalDateTime createdAt = LocalDateTime.of(2026, 8, 3, 20, 52);

    @BeforeEach
    void setUp() {
        sut = new ChatRoomCommandService(cache, persistence, idGenerator, outboxEventListPublishPort, clock,
                new TransactionTemplate(mock(PlatformTransactionManager.class)), popularChatRoomRefresh);
        lenient().when(cache.addToPopularIndex(anyString(), any(), anyDouble())).thenReturn(true);
    }

    @Nested
    @DisplayName("create")
    class CreateTest {

        @Test
        @DisplayName("방과 방장 멤버십을 Mongo 에 바로 저장한 뒤 그 카테고리 인기방 목록에 넣고 방장 활동을 반영하며, Outbox 는 쓰지 않는다")
        void create_shouldPersistThenCache() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);

            sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category));

            ArgumentCaptor<ChatRoom> room = ArgumentCaptor.forClass(ChatRoom.class);
            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).create(room.capture());
            order.verify(cache).addToPopularIndex(id, category, 0.0);
            order.verify(cache).updateLastReadSeq(id, hostId, 0L);
            order.verify(cache).updateActivityScore(id, hostId, 0L);

            assertThat(room.getValue().getId()).isEqualTo(id);
            assertThat(room.getValue().getHostId()).isEqualTo(hostId);
            assertThat(room.getValue().getMemberIds()).containsExactly(hostId);
            assertThat(room.getValue().getCreatedAt()).isEqualTo(createdAt);
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("트랜잭션 안에서는 캐시를 건드리지 않고, 커밋된 뒤에 반영한다")
        void create_shouldCacheOnlyAfterCommit() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);
            TransactionSynchronizationManager.initSynchronization();

            sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category));

            then(persistence).should().create(any());
            then(cache).shouldHaveNoInteractions();

            complete(TransactionSynchronization.STATUS_COMMITTED);

            then(cache).should().addToPopularIndex(id, category, 0.0);
        }

        @Test
        @DisplayName("롤백되면 캐시에 반영하지 않는다")
        void create_shouldNotCache_whenRolledBack() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);
            TransactionSynchronizationManager.initSynchronization();

            sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category));
            complete(TransactionSynchronization.STATUS_ROLLED_BACK);

            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("Mongo 저장이 실패하면 요청이 실패하고 캐시에 쓰지 않는다")
        void create_shouldFailWithoutCache_whenPersistFails() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);
            TemporaryChatPersistenceException failure = new TemporaryChatPersistenceException("mongo down", new RuntimeException());
            doThrow(failure).when(persistence).create(any());

            assertThatThrownBy(() -> sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category)))
                    .isSameAs(failure);

            then(cache).shouldHaveNoInteractions();
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("카테고리 인기방 목록이 없으면(빈 카테고리·유실) Mongo 기준으로 목록을 통째로 만든다")
        void create_shouldRebuildPopularIndex_whenIndexMissing() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);
            given(cache.addToPopularIndex(id, category, 0.0)).willReturn(false);

            sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category));

            then(popularChatRoomRefresh).should().rebuildIndex(category);
        }

        @Test
        @DisplayName("인기방 목록에 넣지 못해도 요청은 성공하고, 다음 재계산에 맡겨 Outbox 에 쓰지 않는다")
        void create_shouldNotPublish_whenPopularIndexAddFails() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);
            doThrow(new RuntimeException("redis down")).when(cache).addToPopularIndex(any(), any(), anyDouble());

            sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category));

            then(outboxEventListPublishPort).shouldHaveNoInteractions();
            then(cache).should().updateLastReadSeq(id, hostId, 0L);
        }
    }

    @Nested
    @DisplayName("update")
    class UpdateTest {

        @Test
        @DisplayName("방장이면 Mongo 를 바로 수정한 뒤 방 정보 캐시를 갱신하지 않고 지운다")
        void update_shouldPersistThenInvalidate() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            ChatRoomUpdateCommand command = new ChatRoomUpdateCommand(id, hostId, newTitle, "new-description", category);

            sut.update(command);

            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).updateRoomAndReturn(id, command.toPayload().toUpdateMap());
            order.verify(cache).invalidateRoom(id, Set.of());
            then(cache).should(never()).addToPopularIndex(anyString(), any(), anyDouble());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("카테고리를 바꾸면 옛 카테고리 인기방 목록에서 빼고 새 카테고리 목록에 바로 넣는다")
        void update_shouldMovePopularIndex_whenCategoryChanges() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));

            sut.update(new ChatRoomUpdateCommand(id, hostId, newTitle, "d", ChatRoomCategory.STUDY));

            InOrder order = inOrder(cache);
            order.verify(cache).invalidateRoom(id, Set.of(category));
            order.verify(cache).addToPopularIndex(id, ChatRoomCategory.STUDY, 0.0);
        }

        @Test
        @DisplayName("방이 없으면 ChatRoomNotFoundException 이고 아무것도 쓰지 않는다")
        void update_shouldThrow_whenRoomNotFound() {
            given(persistence.findById(id)).willReturn(Optional.empty());

            assertThatThrownBy(() -> sut.update(new ChatRoomUpdateCommand(id, hostId, newTitle, "d", category)))
                    .isInstanceOf(ChatRoomNotFoundException.class);

            then(persistence).should(never()).updateRoomAndReturn(anyString(), any());
            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방장이 아니면 거부하고 아무것도 쓰지 않는다")
        void update_shouldReject_whenNotHost() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));

            assertThatThrownBy(() -> sut.update(new ChatRoomUpdateCommand(id, memberId, newTitle, "d", category)))
                    .isInstanceOf(ChatRoomHostMismatchException.class);

            then(persistence).should(never()).updateRoomAndReturn(anyString(), any());
            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("캐시 삭제가 실패하면 같은 삭제를 하는 무효화 이벤트를 남기고 요청은 성공한다")
        void update_shouldPublishCacheInvalidate_whenCacheInvalidateFails() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            doThrow(new RuntimeException("redis down")).when(cache).invalidateRoom(any(), any());

            sut.update(new ChatRoomUpdateCommand(id, hostId, newTitle, "d", category));

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyInvalidate(list, Set.of())));
        }
    }

    @Nested
    @DisplayName("join")
    class JoinTest {

        @Test
        @DisplayName("새 멤버면 Mongo 에 바로 추가한 뒤 방 정보 캐시를 지우고 true 를 돌려준다")
        void join_shouldPersistThenCache() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            given(persistence.joinMembership(id, memberId)).willReturn(true);

            assertThat(sut.join(id, memberId)).isTrue();

            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).joinMembership(id, memberId);
            order.verify(cache).invalidateRoom(id, Set.of());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("이미 멤버면 false 이고 아무것도 쓰지 않는다")
        void join_shouldDoNothing_whenAlreadyMember() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId, memberId))));

            assertThat(sut.join(id, memberId)).isFalse();

            then(persistence).should(never()).joinMembership(anyString(), anyString());
            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("Mongo 추가가 실패하면 요청이 실패하고 캐시에 쓰지 않는다")
        void join_shouldFailWithoutCache_whenPersistFails() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            doThrow(new RuntimeException("mongo down")).when(persistence).joinMembership(id, memberId);

            assertThatThrownBy(() -> sut.join(id, memberId)).hasMessage("mongo down");

            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("읽은 뒤 방이 닫혔으면(마지막 퇴장과 경합) 참여를 거절하고 캐시에 쓰지 않는다")
        void join_shouldReject_whenRoomClosedConcurrently() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            given(persistence.joinMembership(id, memberId)).willReturn(false);

            assertThatThrownBy(() -> sut.join(id, memberId)).isInstanceOf(ChatRoomNotFoundException.class);

            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("캐시 삭제가 실패하면 방 정보 무효화 이벤트를 남기고 true 를 돌려준다")
        void join_shouldPublishCacheInvalidate_whenCacheInvalidateFails() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            given(persistence.joinMembership(id, memberId)).willReturn(true);
            doThrow(new RuntimeException("redis down")).when(cache).invalidateRoom(id, Set.of());

            assertThat(sut.join(id, memberId)).isTrue();

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyInvalidate(list, Set.of())));
        }
    }

    @Nested
    @DisplayName("leave")
    class LeaveTest {

        @Test
        @DisplayName("Mongo 에서 멤버십을 지우고 원자 연산으로 퇴장한 뒤, 방 정보와 퇴장자 활동 캐시를 지운다")
        void leave_shouldConfirmInMongoThenInvalidateCache() {
            given(persistence.leave(id, memberId))
                    .willReturn(Optional.of(new ChatRoomLeaveResult(false, category, oldTitle, Set.of(hostId, memberId))));

            sut.leave(id, memberId);

            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).deleteMembership(id, memberId);
            order.verify(persistence).leave(id, memberId);
            order.verify(cache).invalidateRoom(id, Set.of());
            order.verify(cache).invalidateMembershipActivity(id, memberId);
            then(cache).should(never()).deleteRoom(any(), any(), any(), any());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("마지막 참여자가 나가 방이 닫히면 방 전체 캐시를 지운다(메시지·멤버십 정리는 정리 스케줄러 몫)")
        void leave_shouldDeleteRoomCache_whenRoomClosed() {
            given(persistence.leave(id, memberId))
                    .willReturn(Optional.of(new ChatRoomLeaveResult(true, category, oldTitle, Set.of(memberId))));

            sut.leave(id, memberId);

            then(cache).should().deleteRoom(id, category, oldTitle, Set.of(memberId));
            then(persistence).should(never()).cleanupClosedRoom(anyString());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("중복 퇴장(이미 나갔거나 닫힌 방)은 후속 처리를 반복하지 않는다")
        void leave_shouldDoNothing_whenAlreadyLeft() {
            given(persistence.leave(id, memberId)).willReturn(Optional.empty());
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));

            sut.leave(id, memberId);

            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방이 없으면 ChatRoomNotFoundException 이고 캐시에 쓰지 않는다")
        void leave_shouldThrow_whenRoomNotFound() {
            given(persistence.leave(id, memberId)).willReturn(Optional.empty());
            given(persistence.findById(id)).willReturn(Optional.empty());

            assertThatThrownBy(() -> sut.leave(id, memberId)).isInstanceOf(ChatRoomNotFoundException.class);

            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("Mongo 퇴장이 실패하면 예외를 올리고 캐시를 건드리지 않는다(캐시는 이전 상태 유지)")
        void leave_shouldKeepCache_whenPersistFails() {
            doThrow(new RuntimeException("mongo down")).when(persistence).leave(id, memberId);

            assertThatThrownBy(() -> sut.leave(id, memberId)).hasMessage("mongo down");

            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("Redis 장애여도 퇴장은 확정되고, 캐시 삭제는 보정 이벤트로 재시도한다")
        void leave_shouldPublishCacheRepair_whenRedisDown() {
            given(persistence.leave(id, memberId))
                    .willReturn(Optional.of(new ChatRoomLeaveResult(false, category, oldTitle, Set.of(hostId, memberId))));
            doThrow(new RuntimeException("redis down")).when(cache).invalidateRoom(id, Set.of());
            doThrow(new RuntimeException("redis down")).when(cache).invalidateMembershipActivity(id, memberId);

            sut.leave(id, memberId);

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyInvalidate(list, Set.of())));
            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyEvent(list, ChatRoomMemberActivityCacheInvalidateEvent.class)));
        }
    }

    @Nested
    @DisplayName("delete")
    class DeleteTest {

        @Test
        @DisplayName("방장이면 Mongo 에서 방을 닫은 뒤 캐시를 지운다(메시지·멤버십 정리는 정리 스케줄러 몫)")
        void delete_shouldCloseThenCache() {
            ChatRoom domain = room(Set.of(hostId, memberId));
            given(persistence.findById(id)).willReturn(Optional.of(domain));
            given(persistence.close(id)).willReturn(true);

            sut.delete(id, hostId);

            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).close(id);
            order.verify(cache).deleteRoom(id, category, oldTitle, domain.getMemberIds());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방장이 아니면 거부하고 아무것도 쓰지 않는다")
        void delete_shouldReject_whenNotHost() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId, memberId))));

            assertThatThrownBy(() -> sut.delete(id, memberId)).isInstanceOf(ChatRoomHostMismatchException.class);

            then(persistence).should(never()).close(anyString());
            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("이미 닫힌 방이면 캐시를 다시 지우지 않는다")
        void delete_shouldSkipCache_whenAlreadyClosed() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            given(persistence.close(id)).willReturn(false);

            sut.delete(id, hostId);

            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("캐시 삭제가 실패하면 캐시 보정 이벤트를 남기고 요청은 성공한다")
        void delete_shouldPublishCacheDeleteFallback_whenCacheDeleteFails() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            given(persistence.close(id)).willReturn(true);
            doThrow(new RuntimeException("redis down")).when(cache).deleteRoom(any(), any(), any(), any());

            sut.delete(id, hostId);

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyEvent(list, ChatRoomCacheDeleteEvent.class)));
        }
    }

    @Nested
    @DisplayName("activity")
    class ActivityTest {

        @Test
        @DisplayName("활동 이벤트는 지금처럼 Outbox 에 남기고 캐시의 lastReadSeq 와 activityScore 를 갱신한다")
        void activity_shouldPublishActiveEventAndUpdateCache() {
            sut.activity(new ChatRoomActivityCommand(id, memberId, lastMsgSeq, lastMsgMs));

            InOrder order = inOrder(outboxEventListPublishPort, cache);
            order.verify(outboxEventListPublishPort).publish(argThat(list -> onlyEvent(list, ChatRoomActiveEvent.class)));
            order.verify(cache).updateLastReadSeq(id, memberId, lastMsgSeq);
            order.verify(cache).updateActivityScore(id, memberId, lastMsgMs);
            then(persistence).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("캐시 갱신이 실패하면 활동 캐시 무효화 이벤트를 남긴다")
        void activity_shouldPublishActivityInvalidate_whenCacheFails() {
            doThrow(new RuntimeException("redis down")).when(cache).updateLastReadSeq(id, memberId, lastMsgSeq);

            sut.activity(new ChatRoomActivityCommand(id, memberId, lastMsgSeq, lastMsgMs));

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyEvent(list, ChatRoomMemberActivityCacheInvalidateEvent.class)));
            then(cache).should(never()).updateActivityScore(any(), any(), anyLong());
        }

        @Test
        @DisplayName("활동 이벤트 발행 중 일반 예외는 ChatRoomEventPublishException 으로 감싼다")
        void activity_shouldWrapUnexpectedOutboxException() {
            RuntimeException failure = new RuntimeException("outbox failed");
            doThrow(failure).when(outboxEventListPublishPort).publish(any(ChatRoomEventList.class));

            assertThatThrownBy(() -> sut.activity(new ChatRoomActivityCommand(id, memberId, lastMsgSeq, lastMsgMs)))
                    .isInstanceOf(ChatRoomEventPublishException.class)
                    .hasCause(failure);

            then(cache).shouldHaveNoInteractions();
        }
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void complete(int status) {
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        if (status == TransactionSynchronization.STATUS_COMMITTED) {
            synchronizations.forEach(TransactionSynchronization::afterCommit);
        }
        synchronizations.forEach(synchronization -> synchronization.afterCompletion(status));
        TransactionSynchronizationManager.clearSynchronization();
    }

    private ChatRoom room(Set<String> memberIds) {
        return ChatRoom.rehydrate(id, hostId, oldTitle, "description", category, memberIds, 0L, createdAt);
    }

    private boolean onlyInvalidate(AbstractOutboxEventList list, Set<ChatRoomCategory> categories) {
        return onlyEvent(list, ChatRoomInfoCacheInvalidateEvent.class)
                && list.getEventList().get(0).getBody() instanceof ChatRoomInfoCacheInvalidateEvent event
                && event.getId().equals(id)
                && event.getCategories().equals(categories);
    }

    private static boolean onlyEvent(AbstractOutboxEventList list, Class<?> type) {
        return list.getEventList().size() == 1 && type.isInstance(list.getEventList().get(0).getBody());
    }
}
