package org.example.chat.chatroom.application.service;

import org.example.chat.chatroom.application.event.ChatRoomActiveEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheActivityInvalidateEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheDeleteEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheInfoInvalidateEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheSaveEvent;
import org.example.chat.chatroom.application.event.ChatRoomCacheUpdateEvent;
import org.example.chat.chatroom.application.event.ChatRoomEventList;
import org.example.chat.chatroom.application.exception.ChatRoomEventPublishException;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatroom.application.port.in.ChatRoomQueryUseCase;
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
import java.util.OptionalLong;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
    private ChatRoomQueryUseCase chatRoomQueryUseCase;

    @Mock
    private ChatRoomIdGeneratorPort idGenerator;

    @Mock
    private OutboxEventListPublishPort outboxEventListPublishPort;

    @Mock
    private Clock clock;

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
        sut = new ChatRoomCommandService(cache, persistence, chatRoomQueryUseCase, idGenerator, outboxEventListPublishPort, clock);
    }

    @Nested
    @DisplayName("create")
    class CreateTest {

        @Test
        @DisplayName("방과 방장 멤버십을 Mongo 에 바로 저장한 뒤 캐시에 방과 방장 활동을 반영하고, Outbox 는 쓰지 않는다")
        void create_shouldPersistThenCache() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);

            sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category));

            ArgumentCaptor<ChatRoom> room = ArgumentCaptor.forClass(ChatRoom.class);
            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).create(room.capture());
            order.verify(cache).save(room.getValue());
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

            then(cache).should().save(any());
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
        @DisplayName("캐시 저장이 실패하면 캐시 보정 이벤트만 Outbox 에 남기고 요청은 성공한다")
        void create_shouldPublishCacheSaveFallback_whenCacheSaveFails() {
            given(idGenerator.generate()).willReturn(id);
            given(clock.nowLocalDateTime()).willReturn(createdAt);
            doThrow(new RuntimeException("redis down")).when(cache).save(any());

            sut.create(new ChatRoomCreateCommand(hostId, "title", "description", category));

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyEvent(list, ChatRoomCacheSaveEvent.class)));
            then(cache).should().updateLastReadSeq(id, hostId, 0L);
        }
    }

    @Nested
    @DisplayName("update")
    class UpdateTest {

        @Test
        @DisplayName("방장이면 Mongo 를 바로 수정한 뒤 캐시를 수정한다")
        void update_shouldPersistThenCache() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            ChatRoomUpdateCommand command = new ChatRoomUpdateCommand(id, hostId, newTitle, "new-description", category);

            sut.update(command);

            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).updateRoomAndReturn(id, command.toPayload().toUpdateMap());
            order.verify(cache).updateRoom(id, command.toPayload().toUpdateMap(), oldTitle);
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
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
        @DisplayName("캐시 수정이 실패하면 캐시 보정 이벤트를 남기고 요청은 성공한다")
        void update_shouldPublishCacheUpdateFallback_whenCacheUpdateFails() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            doThrow(new RuntimeException("redis down")).when(cache).updateRoom(any(), any(), any());

            sut.update(new ChatRoomUpdateCommand(id, hostId, newTitle, "d", category));

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyEvent(list, ChatRoomCacheUpdateEvent.class)));
        }
    }

    @Nested
    @DisplayName("join")
    class JoinTest {

        @Test
        @DisplayName("새 멤버면 Mongo 에 바로 추가한 뒤 캐시에 반영하고 true 를 돌려준다")
        void join_shouldPersistThenCache() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));

            assertThat(sut.join(id, memberId)).isTrue();

            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).joinMembership(id, memberId);
            order.verify(cache).joinMembership(id, memberId);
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
        @DisplayName("캐시 반영이 실패하면 방 정보 캐시 무효화 이벤트를 남기고 true 를 돌려준다")
        void join_shouldPublishInfoInvalidate_whenCacheJoinFails() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
            doThrow(new RuntimeException("redis down")).when(cache).joinMembership(id, memberId);

            assertThat(sut.join(id, memberId)).isTrue();

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyEvent(list, ChatRoomCacheInfoInvalidateEvent.class)));
        }
    }

    @Nested
    @DisplayName("leave")
    class LeaveTest {

        @Test
        @DisplayName("Redis 에서 제거한 뒤 남은 수가 0 이면 Mongo 에서 방을 삭제하고 캐시를 지운다")
        void leave_shouldDeleteRoom_whenNoMemberRemains() {
            ChatRoom domain = room(Set.of(hostId, memberId));
            given(chatRoomQueryUseCase.getRoom(id)).willReturn(domain);
            given(cache.leaveMembership(id, memberId)).willReturn(OptionalLong.of(0));

            sut.leave(id, memberId);

            InOrder order = inOrder(cache, persistence);
            order.verify(cache).leaveMembership(id, memberId);
            order.verify(persistence).deleteById(id);
            order.verify(cache).deleteRoom(id, category, oldTitle, domain.getMemberIds());
            then(persistence).should(never()).leaveMembership(anyString(), anyString());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("멤버가 남아 있으면 Mongo 에서 그 멤버만 뺀다")
        void leave_shouldRemoveMember_whenMembersRemain() {
            given(chatRoomQueryUseCase.getRoom(id)).willReturn(room(Set.of(hostId, memberId)));
            given(cache.leaveMembership(id, memberId)).willReturn(OptionalLong.of(1));

            sut.leave(id, memberId);

            InOrder order = inOrder(cache, persistence);
            order.verify(cache).leaveMembership(id, memberId);
            order.verify(persistence).leaveMembership(id, memberId);
            then(persistence).should(never()).deleteById(anyString());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("Redis 에서 제거한 멤버가 없으면 Mongo 에 쓰지 않는다")
        void leave_shouldDoNothing_whenMemberDoesNotExist() {
            given(chatRoomQueryUseCase.getRoom(id)).willReturn(room(Set.of(hostId, memberId)));
            given(cache.leaveMembership(id, memberId)).willReturn(OptionalLong.empty());

            sut.leave(id, memberId);

            then(persistence).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방이 없으면 ChatRoomNotFoundException 이고 아무것도 쓰지 않는다")
        void leave_shouldThrow_whenRoomNotFound() {
            given(chatRoomQueryUseCase.getRoom(id)).willThrow(new ChatRoomNotFoundException(id));

            assertThatThrownBy(() -> sut.leave(id, memberId)).isInstanceOf(ChatRoomNotFoundException.class);

            then(cache).shouldHaveNoInteractions();
            then(persistence).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("메서드가 끝난 뒤 Mongo 커밋이 실패해도 방 정보 캐시를 무효화한다")
        void leave_shouldInvalidateCache_whenCommitFails() {
            given(chatRoomQueryUseCase.getRoom(id)).willReturn(room(Set.of(hostId, memberId)));
            given(cache.leaveMembership(id, memberId)).willReturn(OptionalLong.of(1));

            inTransaction(() -> sut.leave(id, memberId), TransactionSynchronization.STATUS_UNKNOWN);

            then(cache).should().invalidateRoomInfo(id);
        }

        @Test
        @DisplayName("커밋되면 방 정보 캐시를 무효화하지 않는다")
        void leave_shouldNotInvalidateCache_whenCommitted() {
            given(chatRoomQueryUseCase.getRoom(id)).willReturn(room(Set.of(hostId, memberId)));
            given(cache.leaveMembership(id, memberId)).willReturn(OptionalLong.of(1));

            inTransaction(() -> sut.leave(id, memberId), TransactionSynchronization.STATUS_COMMITTED);

            then(cache).should(never()).invalidateRoomInfo(anyString());
        }

        @Test
        @DisplayName("Mongo 퇴장이 실패하면 먼저 바꾼 방 정보 캐시를 무효화하고 예외를 올린다")
        void leave_shouldInvalidateCache_whenPersistFails() {
            given(chatRoomQueryUseCase.getRoom(id)).willReturn(room(Set.of(hostId, memberId)));
            given(cache.leaveMembership(id, memberId)).willReturn(OptionalLong.of(1));
            doThrow(new RuntimeException("mongo down")).when(persistence).leaveMembership(id, memberId);

            assertThatThrownBy(() -> inTransaction(() -> sut.leave(id, memberId), TransactionSynchronization.STATUS_ROLLED_BACK))
                    .hasMessage("mongo down");

            then(cache).should().invalidateRoomInfo(id);
        }

        @Test
        @DisplayName("마지막 멤버 퇴장의 Mongo 삭제가 실패해도 방 정보 캐시를 무효화하고 캐시 삭제는 하지 않는다")
        void leave_shouldInvalidateCache_whenDeleteFails() {
            given(chatRoomQueryUseCase.getRoom(id)).willReturn(room(Set.of(hostId, memberId)));
            given(cache.leaveMembership(id, memberId)).willReturn(OptionalLong.of(0));
            doThrow(new RuntimeException("mongo down")).when(persistence).deleteById(id);

            assertThatThrownBy(() -> inTransaction(() -> sut.leave(id, memberId), TransactionSynchronization.STATUS_ROLLED_BACK))
                    .hasMessage("mongo down");

            then(cache).should().invalidateRoomInfo(id);
            then(cache).should(never()).deleteRoom(any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("delete")
    class DeleteTest {

        @Test
        @DisplayName("방장이면 Mongo 에서 바로 삭제한 뒤 캐시를 지운다")
        void delete_shouldPersistThenCache() {
            ChatRoom domain = room(Set.of(hostId, memberId));
            given(persistence.findById(id)).willReturn(Optional.of(domain));

            sut.delete(id, hostId);

            InOrder order = inOrder(persistence, cache);
            order.verify(persistence).deleteById(id);
            order.verify(cache).deleteRoom(id, category, oldTitle, domain.getMemberIds());
            then(outboxEventListPublishPort).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("방장이 아니면 거부하고 아무것도 쓰지 않는다")
        void delete_shouldReject_whenNotHost() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId, memberId))));

            assertThatThrownBy(() -> sut.delete(id, memberId)).isInstanceOf(ChatRoomHostMismatchException.class);

            then(persistence).should(never()).deleteById(anyString());
            then(cache).shouldHaveNoInteractions();
        }

        @Test
        @DisplayName("캐시 삭제가 실패하면 캐시 보정 이벤트를 남기고 요청은 성공한다")
        void delete_shouldPublishCacheDeleteFallback_whenCacheDeleteFails() {
            given(persistence.findById(id)).willReturn(Optional.of(room(Set.of(hostId))));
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

            then(outboxEventListPublishPort).should().publish(argThat(list -> onlyEvent(list, ChatRoomCacheActivityInvalidateEvent.class)));
            then(cache).should(never()).updateActivityScore(any(), any(), any());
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

    /** 트랜잭션 프록시를 대신해 동기화를 열고, 호출이 끝나면 주어진 결과로 트랜잭션을 마친다(예외가 나면 롤백). */
    private void inTransaction(Runnable call, int status) {
        TransactionSynchronizationManager.initSynchronization();
        try {
            call.run();
        } catch (RuntimeException e) {
            complete(TransactionSynchronization.STATUS_ROLLED_BACK);
            throw e;
        }
        complete(status);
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

    private static boolean onlyEvent(AbstractOutboxEventList list, Class<?> type) {
        return list.getEventList().size() == 1 && type.isInstance(list.getEventList().get(0));
    }
}
