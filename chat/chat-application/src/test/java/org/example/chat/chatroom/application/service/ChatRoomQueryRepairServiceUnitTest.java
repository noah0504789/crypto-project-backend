package org.example.chat.chatroom.application.service;

import org.example.chat.chatroom.application.properties.PopularChatRoomProperties;
import org.example.chat.chatroom.application.port.in.PopularChatRoomRefreshUseCase;
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery;
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery;
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.cache.application.exception.ChatCacheRepairUnavailableException;
import org.example.chat.cache.application.port.out.CacheRepairPort;
import org.example.chat.chatroom.application.properties.MyChatRoomProperties;
import org.example.chat.chatroom.application.service.result.MyChatRoomState;
import org.example.chat.chatroom.domain.service.MyChatRoomScoreCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatRoomQueryRepairServiceUnitTest {

    private static final MyChatRoomProperties MY_CHAT_ROOM_PROPERTIES = new MyChatRoomProperties(300);

    @Mock
    private ChatRoomCachePort cache;

    @Mock
    private ChatRoomPersistencePort persistence;

    @Mock
    private CacheRepairPort cacheRepair;

    @Mock
    private PopularChatRoomRefreshUseCase popularChatRoomRefresh;

    private ChatRoomQueryRepairService sut;


    @BeforeEach
    void setUp() {
        sut = new ChatRoomQueryRepairService(cache, persistence, MY_CHAT_ROOM_PROPERTIES, cacheRepair,
                popularChatRoomRefresh, new PopularChatRoomProperties(100));
    }

    @Mock
    private ChatRoom room;

    @Mock
    private ChatRoom room2;

    @Nested
    @DisplayName("repairRoom")
    class RepairRoomTest {

        @Test
        @DisplayName("락 내부 double-check에서 캐시 히트 시 영속 저장소를 조회하지 않고 캐시된 채팅방을 반환한다")
        void should_return_cached_room_without_persistence_when_double_check_hits() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.findById("room-1"))
                    .thenReturn(Optional.of(room));

            // when
            ChatRoom result = sut.repairRoom("room-1");

            // then
            assertThat(result).isSameAs(room);

            verify(cacheRepair).repair(
                    anyString(),
                    any()
            );
            verify(persistence, never()).findByIdWithLatestMessage(anyString());
            verify(cache, never()).warmUp(any());
        }

        @Test
        @DisplayName("캐시 미스 시 영속 저장소에서 채팅방을 조회하고 캐시를 warm-up 한다")
        void should_load_room_from_persistence_and_warm_up_when_cache_misses() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.findById("room-1"))
                    .thenReturn(Optional.empty());
            when(persistence.findByIdWithLatestMessage("room-1"))
                    .thenReturn(Optional.of(room));

            // when
            ChatRoom result = sut.repairRoom("room-1");

            // then
            assertThat(result).isSameAs(room);

            verify(persistence, times(1)).findByIdWithLatestMessage("room-1");
            verify(cache, times(1)).warmUp(room);
        }

        @Test
        @DisplayName("캐시 warm-up에 실패해도 영속 저장소에서 조회한 채팅방을 반환한다")
        void should_return_room_even_when_warm_up_fails() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.findById("room-1"))
                    .thenReturn(Optional.empty());
            when(persistence.findByIdWithLatestMessage("room-1"))
                    .thenReturn(Optional.of(room));
            doThrow(new RuntimeException("redis failed"))
                    .when(cache)
                    .warmUp(room);

            // when
            ChatRoom result = sut.repairRoom("room-1");

            // then
            assertThat(result).isSameAs(room);

            verify(persistence, times(1)).findByIdWithLatestMessage("room-1");
            verify(cache, times(1)).warmUp(room);
        }

        @Test
        @DisplayName("영속 저장소에도 채팅방이 없으면 ChatRoomNotFoundException을 던진다")
        void should_throw_not_found_exception_when_room_does_not_exist() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.findById("room-1"))
                    .thenReturn(Optional.empty());
            when(persistence.findByIdWithLatestMessage("room-1"))
                    .thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> sut.repairRoom("room-1"))
                    .isInstanceOf(ChatRoomNotFoundException.class);

            verify(cache, never()).warmUp(any());
        }
    }

    @Nested
    @DisplayName("repairRoomsByIds")
    class RepairRoomsByIdsTest {

        @Test
        @DisplayName("미스난 roomId만 repairRoom 흐름으로 복구한다")
        void should_repair_only_missed_room_ids() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.findById("room-1"))
                    .thenReturn(Optional.empty());
            when(persistence.findByIdWithLatestMessage("room-1"))
                    .thenReturn(Optional.of(room));

            when(cache.findById("room-2"))
                    .thenReturn(Optional.empty());
            when(persistence.findByIdWithLatestMessage("room-2"))
                    .thenReturn(Optional.of(room2));

            // when
            List<ChatRoom> result = sut.repairRoomsByIds(List.of("room-1", "room-2"));

            // then
            assertThat(result).containsExactly(room, room2);

            verify(persistence).findByIdWithLatestMessage("room-1");
            verify(persistence).findByIdWithLatestMessage("room-2");
            verify(cache).warmUp(room);
            verify(cache).warmUp(room2);
        }

        @Test
        @DisplayName("DB에도 없는 roomId는 건너뛰고 복구 가능한 채팅방만 반환한다")
        void should_skip_not_found_room_when_repair_by_ids() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.findById("room-1"))
                    .thenReturn(Optional.empty());
            when(persistence.findByIdWithLatestMessage("room-1"))
                    .thenReturn(Optional.of(room));

            when(cache.findById("dead-room"))
                    .thenReturn(Optional.empty());
            when(persistence.findByIdWithLatestMessage("dead-room"))
                    .thenReturn(Optional.empty());

            // when
            List<ChatRoom> result = sut.repairRoomsByIds(List.of("room-1", "dead-room"));

            // then
            assertThat(result).containsExactly(room);

            verify(cache).warmUp(room);
            verify(cache, never()).warmUp(room2);
        }

        @Test
        @DisplayName("방 하나라도 repair 일시 장애면 일부가 빠진 목록 대신 예외를 올린다")
        void should_propagate_unavailable_instead_of_partial_list() {
            // given
            ChatCacheRepairUnavailableException unavailable =
                    new ChatCacheRepairUnavailableException("chatroom:findById:slow-room", new RuntimeException());

            when(cacheRepair.repair(eq("chatroom:findById:room-1"), any()))
                    .thenReturn(room);
            when(cacheRepair.repair(eq("chatroom:findById:slow-room"), any()))
                    .thenThrow(unavailable);

            // when & then
            assertThatThrownBy(() -> sut.repairRoomsByIds(List.of("room-1", "slow-room")))
                    .isSameAs(unavailable);
        }

        @Test
        @DisplayName("roomId 목록이 null이면 빈 목록을 반환한다")
        void should_return_empty_list_when_room_ids_is_null() {
            // when
            List<ChatRoom> result = sut.repairRoomsByIds(null);

            // then
            assertThat(result).isEmpty();

            verify(cacheRepair, never()).repair(anyString(), any());
        }

        @Test
        @DisplayName("roomId 목록이 비어 있으면 빈 목록을 반환한다")
        void should_return_empty_list_when_room_ids_is_empty() {
            // when
            List<ChatRoom> result = sut.repairRoomsByIds(List.of());

            // then
            assertThat(result).isEmpty();

            verify(cacheRepair, never()).repair(anyString(), any());
        }
    }

    @Nested
    @DisplayName("repairPopularRooms")
    class RepairPopularRoomsTest {

        @Test
        @DisplayName("락 내부 double-check에서 전체 히트 시 영속 저장소를 조회하지 않고 인기 채팅방 목록을 반환한다")
        void should_return_cached_popular_rooms_without_persistence_when_double_check_all_hits() {
            // given
            givenLockExecutorRunsSupplier();

            ChatRoomCacheLookupResult cached = allHit(List.of("room-1"), List.of(room));

            when(cache.listPopularRooms(ChatRoomCategory.FREE, 10))
                    .thenReturn(cached);

            // when
            List<ChatRoom> result = sut.repairPopularRooms(ChatRoomCategory.FREE, 10);

            // then
            assertThat(result).containsExactly(room);

            verify(persistence, never()).listPopularRooms(any(), anyInt());
            verify(cache, never()).warmUpList(anyList());
        }

        @Test
        @DisplayName("인덱스가 없으면 상위 N개로 인기방 목록을 통째로 다시 만들고, 이번 페이지만 warm-up 해 돌려준다")
        void should_rebuild_popular_index_and_return_page_when_index_missing() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.listPopularRooms(ChatRoomCategory.FREE, 1))
                    .thenReturn(noIndex());
            when(popularChatRoomRefresh.rebuildIndex(ChatRoomCategory.FREE))
                    .thenReturn(List.of(room, room2));

            // when
            List<ChatRoom> result = sut.repairPopularRooms(ChatRoomCategory.FREE, 1);

            // then
            assertThat(result).containsExactly(room);

            verify(popularChatRoomRefresh, times(1)).rebuildIndex(ChatRoomCategory.FREE);
            verify(persistence, never()).listPopularRooms(any(), anyInt());
            verify(cache, times(1)).warmUpList(eq(List.of(room)));
        }

        @Test
        @DisplayName("요청 크기가 목록 상한보다 크면 목록을 만들지 않고 영속 저장소에서 바로 읽는다")
        void should_load_directly_when_limit_exceeds_index_size() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.listPopularRooms(ChatRoomCategory.FREE, 101))
                    .thenReturn(noIndex());
            when(persistence.listPopularRooms(ChatRoomCategory.FREE, 101))
                    .thenReturn(List.of(room));

            // when
            List<ChatRoom> result = sut.repairPopularRooms(ChatRoomCategory.FREE, 101);

            // then
            assertThat(result).containsExactly(room);
            verify(popularChatRoomRefresh, never()).rebuildIndex(any());
        }

        @Test
        @DisplayName("부분 미스면 미스난 방만 락 안에서 한 번에 읽고 원래 순서대로 반환한다")
        void should_repair_only_missed_rooms_when_partially_misses() {
            // given
            givenLockExecutorRunsSupplier();

            when(room.getId()).thenReturn("room-1");
            when(room2.getId()).thenReturn("room-2");

            ChatRoomCacheLookupResult cached = new ChatRoomCacheLookupResult(
                    List.of("room-1", "room-2"),
                    List.of(room),
                    List.of("room-2")
            );

            when(cache.listPopularRooms(ChatRoomCategory.FREE, 10))
                    .thenReturn(cached);
            when(persistence.listByIdsWithLatestMessage(List.of("room-2")))
                    .thenReturn(List.of(room2));

            // when
            List<ChatRoom> result = sut.repairPopularRooms(ChatRoomCategory.FREE, 10);

            // then
            assertThat(result).containsExactly(room, room2);

            verify(persistence, never()).listPopularRooms(any(), anyInt());
            verify(persistence).listByIdsWithLatestMessage(List.of("room-2"));
            verify(persistence, never()).findByIdWithLatestMessage(anyString());
            verify(cache).warmUpList(List.of(room2));
            verify(cacheRepair, times(1)).repair(anyString(), any());
        }

        @Test
        @DisplayName("영속 저장소 조회 결과가 비어 있으면 빈 목록을 반환하고 warm-up 하지 않는다")
        void should_return_empty_list_and_not_warm_up_when_not_found() {
            // given
            givenLockExecutorRunsSupplier();

            when(cache.listPopularRooms(ChatRoomCategory.FREE, 10))
                    .thenReturn(noIndex());
            when(popularChatRoomRefresh.rebuildIndex(ChatRoomCategory.FREE))
                    .thenReturn(List.of());

            // when
            List<ChatRoom> result = sut.repairPopularRooms(ChatRoomCategory.FREE, 10);

            // then
            assertThat(result).isEmpty();

            verify(cache, never()).warmUpList(anyList());
        }

        @Test
        @DisplayName("목록 warm-up에 실패해도 영속 저장소에서 조회한 목록을 반환한다")
        void should_return_stored_list_even_when_warm_up_list_fails() {
            // given
            givenLockExecutorRunsSupplier();

            List<ChatRoom> stored = List.of(room, room2);

            when(cache.listPopularRooms(ChatRoomCategory.FREE, 10))
                    .thenReturn(noIndex());
            when(popularChatRoomRefresh.rebuildIndex(ChatRoomCategory.FREE))
                    .thenReturn(stored);
            doThrow(new RuntimeException("redis failed"))
                    .when(cache)
                    .warmUpList(anyList());

            // when
            List<ChatRoom> result = sut.repairPopularRooms(ChatRoomCategory.FREE, 10);

            // then
            assertThat(result).containsExactly(room, room2);

            verify(cache, times(1)).warmUpList(eq(stored));
        }
    }

    @Nested
    @DisplayName("repairPopularRoomsAfter")
    class RepairPopularRoomsAfterTest {

        @Test
        @DisplayName("인덱스가 없으면 영속 저장소에서 다음 인기 채팅방 목록을 조회하고 warm-up 한다")
        void should_load_popular_rooms_after_from_persistence_and_warm_up_when_index_missing() {
            // given
            givenLockExecutorRunsSupplier();

            List<ChatRoom> stored = List.of(room, room2);
            ListPopularChatRoomsQuery query = popularRoomsAfterQuery();

            when(cache.listPopularRoomsAfter(ChatRoomCategory.FREE, "last-room", 100L, 10))
                    .thenReturn(noIndex());
            when(persistence.listPopularRoomsAfter(ChatRoomCategory.FREE, "last-room", 100L, 10))
                    .thenReturn(stored);

            // when
            List<ChatRoom> result = sut.repairPopularRoomsAfter(query);

            // then
            assertThat(result).containsExactly(room, room2);

            verify(persistence, times(1))
                    .listPopularRoomsAfter(ChatRoomCategory.FREE, "last-room", 100L, 10);
            verify(cache, times(1)).warmUpList(eq(stored));
        }

        @Test
        @DisplayName("부분 미스면 미스난 방만 락 안에서 한 번에 읽고 원래 순서대로 반환한다")
        void should_repair_only_missed_rooms_when_partially_misses() {
            // given
            givenLockExecutorRunsSupplier();

            when(room.getId()).thenReturn("room-1");
            when(room2.getId()).thenReturn("room-2");

            ChatRoomCacheLookupResult cached = new ChatRoomCacheLookupResult(
                    List.of("room-1", "room-2"),
                    List.of(room),
                    List.of("room-2")
            );

            ListPopularChatRoomsQuery query = popularRoomsAfterQuery();

            when(cache.listPopularRoomsAfter(ChatRoomCategory.FREE, "last-room", 100L, 10))
                    .thenReturn(cached);
            when(persistence.listByIdsWithLatestMessage(List.of("room-2")))
                    .thenReturn(List.of(room2));

            // when
            List<ChatRoom> result = sut.repairPopularRoomsAfter(query);

            // then
            assertThat(result).containsExactly(room, room2);

            verify(persistence, never()).listPopularRoomsAfter(any(), anyString(), anyLong(), anyInt());
            verify(persistence).listByIdsWithLatestMessage(List.of("room-2"));
            verify(persistence, never()).findByIdWithLatestMessage(anyString());
            verify(cache).warmUpList(List.of(room2));
            verify(cacheRepair, times(1)).repair(anyString(), any());
        }
    }

    @Nested
    @DisplayName("repairMyRooms")
    class RepairMyRoomsTest {

        @Test
        @DisplayName("락 내부 double-check에서 전체 히트 시 영속 저장소를 조회하지 않고 최근 활성 채팅방 목록을 반환한다")
        void should_return_cached_my_rooms_without_persistence_when_double_check_all_hits() {
            // given
            givenLockExecutorRunsSupplier();

            ChatRoomCacheLookupResult cached = allHit(List.of("room-1"), List.of(room));

            when(cache.listLatestActiveRooms("member-1", 10))
                    .thenReturn(cached);

            // when
            List<ChatRoom> result = sut.repairMyRooms("member-1", 10);

            // then
            assertThat(result).containsExactly(room);

            verify(persistence, never()).listMyRoomStates(anyString());
            verify(cache, never()).warmUpList(anyList());
        }

        @Test
        @DisplayName("인덱스가 없으면 Mongo 의 방 watermark 와 읽음 위치로 정렬 인덱스를 재생성하고 warm-up 한다")
        void should_rebuild_my_room_index_from_persistence_when_index_missing() {
            // given
            givenLockExecutorRunsSupplier();
            givenUnreadRoom(room, "room-1", 200L);
            givenReadRoom(room2, "room-2", 100L);

            when(cache.listLatestActiveRooms("member-1", 10))
                    .thenReturn(noIndex());
            when(persistence.listMyRoomStates("member-1"))
                    .thenReturn(List.of(new MyChatRoomState(room2, 5L), new MyChatRoomState(room, 0L)));

            // when
            List<ChatRoom> result = sut.repairMyRooms("member-1", 10);

            // then: 안읽은 방이 위로 온다
            assertThat(result).containsExactly(room, room2);

            verify(cache).warmUpList(eq(List.of(room, room2)));
            verify(cache).rebuildActiveIndex(
                    "member-1",
                    Map.of(
                            "room-1", MyChatRoomScoreCalculator.unread(200L),
                            "room-2", MyChatRoomScoreCalculator.read(100L)
                    )
            );
        }

        @Test
        @DisplayName("복구 상한은 전체 방의 점수를 계산한 뒤 적용한다")
        void should_apply_rebuild_limit_after_scoring_all_rooms() {
            // given
            sut = new ChatRoomQueryRepairService(
                    cache,
                    persistence,
                    new MyChatRoomProperties(1),
                    cacheRepair,
                    popularChatRoomRefresh,
                    new PopularChatRoomProperties(100)
            );
            givenLockExecutorRunsSupplier();
            when(room2.lastMsgCreatedAtMs()).thenReturn(2_000L);
            when(room2.hasUnread(anyLong())).thenReturn(false);
            givenUnreadRoom(room, "room-1", 1_000L);

            when(cache.listLatestActiveRooms("member-1", 10))
                    .thenReturn(noIndex());
            when(persistence.listMyRoomStates("member-1"))
                    .thenReturn(List.of(new MyChatRoomState(room2, 9L), new MyChatRoomState(room, 0L)));

            // when
            List<ChatRoom> result = sut.repairMyRooms("member-1", 10);

            // then: 가입 순서와 무관하게 실제 점수가 높은 방을 남긴다
            assertThat(result).containsExactly(room);
            verify(cache).warmUpList(List.of(room));
            verify(cache).rebuildActiveIndex(
                    "member-1",
                    Map.of("room-1", MyChatRoomScoreCalculator.unread(1_000L))
            );
        }

        @Test
        @DisplayName("부분 미스면 미스난 방만 락 안에서 한 번에 읽고 원래 순서대로 반환한다")
        void should_repair_only_missed_rooms_when_partially_misses() {
            // given
            givenLockExecutorRunsSupplier();

            when(room.getId()).thenReturn("room-1");
            when(room2.getId()).thenReturn("room-2");

            ChatRoomCacheLookupResult cached = new ChatRoomCacheLookupResult(
                    List.of("room-1", "room-2"),
                    List.of(room),
                    List.of("room-2")
            );

            when(cache.listLatestActiveRooms("member-1", 10))
                    .thenReturn(cached);
            when(persistence.listByIdsWithLatestMessage(List.of("room-2")))
                    .thenReturn(List.of(room2));

            // when
            List<ChatRoom> result = sut.repairMyRooms("member-1", 10);

            // then
            assertThat(result).containsExactly(room, room2);

            verify(persistence, never()).listMyRoomStates(anyString());
            verify(persistence).listByIdsWithLatestMessage(List.of("room-2"));
            verify(persistence, never()).findByIdWithLatestMessage(anyString());
            verify(cache).warmUpList(List.of(room2));
            verify(cacheRepair, times(1)).repair(anyString(), any());
        }
    }

    @Nested
    @DisplayName("repairMyRoomsBefore")
    class RepairMyRoomsBeforeTest {

        @Test
        @DisplayName("인덱스가 없으면 인덱스를 재생성하고 커서보다 뒤에 오는 방만 돌려준다")
        void should_rebuild_my_room_index_and_return_rooms_after_cursor_when_index_missing() {
            // given
            givenLockExecutorRunsSupplier();
            givenReadRoom(room, "room-1", 2000L);
            givenReadRoom(room2, "room-2", 1000L);

            ListMyChatRoomsQuery query = myRoomsBeforeQuery();
            long cursorScore = MyChatRoomScoreCalculator.read(1500L);

            when(cache.listActiveRoomsBefore("member-1", "last-room", cursorScore, 10))
                    .thenReturn(noIndex());
            when(persistence.listMyRoomStates("member-1"))
                    .thenReturn(List.of(new MyChatRoomState(room, 9L), new MyChatRoomState(room2, 9L)));

            // when
            List<ChatRoom> result = sut.repairMyRoomsBefore(query, cursorScore);

            // then: 커서보다 점수가 낮은 방만 남는다. 인덱스 재생성은 전체로 한다
            assertThat(result).containsExactly(room2);

            verify(cache).warmUpList(eq(List.of(room, room2)));
            verify(cache).rebuildActiveIndex(
                    "member-1",
                    Map.of(
                            "room-1", MyChatRoomScoreCalculator.read(2000L),
                            "room-2", MyChatRoomScoreCalculator.read(1000L)
                    )
            );
        }

        @Test
        @DisplayName("부분 미스면 미스난 방만 락 안에서 한 번에 읽고 원래 순서대로 반환한다")
        void should_repair_only_missed_rooms_when_partially_misses() {
            // given
            givenLockExecutorRunsSupplier();

            when(room.getId()).thenReturn("room-1");
            when(room2.getId()).thenReturn("room-2");

            ChatRoomCacheLookupResult cached = new ChatRoomCacheLookupResult(
                    List.of("room-1", "room-2"),
                    List.of(room),
                    List.of("room-2")
            );

            ListMyChatRoomsQuery query = myRoomsBeforeQuery();

            when(cache.listActiveRoomsBefore("member-1", "last-room", 1234L, 10))
                    .thenReturn(cached);
            when(persistence.listByIdsWithLatestMessage(List.of("room-2")))
                    .thenReturn(List.of(room2));

            // when
            List<ChatRoom> result = sut.repairMyRoomsBefore(query, 1234L);

            // then
            assertThat(result).containsExactly(room, room2);

            verify(persistence, never()).listMyRoomStates(anyString());
            verify(persistence).listByIdsWithLatestMessage(List.of("room-2"));
            verify(persistence, never()).findByIdWithLatestMessage(anyString());
            verify(cache).warmUpList(List.of(room2));
            verify(cacheRepair, times(1)).repair(anyString(), any());
        }
    }

    private void givenUnreadRoom(ChatRoom target, String roomId, long lastMsgCreatedAtMs) {
        when(target.getId()).thenReturn(roomId);
        when(target.lastMsgCreatedAtMs()).thenReturn(lastMsgCreatedAtMs);
        when(target.hasUnread(anyLong())).thenReturn(true);
    }

    private void givenReadRoom(ChatRoom target, String roomId, long lastMsgCreatedAtMs) {
        when(target.getId()).thenReturn(roomId);
        when(target.lastMsgCreatedAtMs()).thenReturn(lastMsgCreatedAtMs);
        when(target.hasUnread(anyLong())).thenReturn(false);
    }

    private void givenLockExecutorRunsSupplier() {
        when(cacheRepair.repair(
                anyString(),
                any()
        )).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });
    }

    private ListPopularChatRoomsQuery popularRoomsAfterQuery() {
        return ListPopularChatRoomsQuery.nextPage(
                ChatRoomCategory.FREE,
                "last-room",
                100L,
                10
        );
    }

    private ListMyChatRoomsQuery myRoomsBeforeQuery() {
        return ListMyChatRoomsQuery.nextPage(
                "member-1",
                "last-room",
                true,
                1234L,
                10
        );
    }

    private ChatRoomCacheLookupResult noIndex() {
        return new ChatRoomCacheLookupResult(
                List.of(),
                List.of(),
                List.of()
        );
    }

    private ChatRoomCacheLookupResult allHit(List<String> orderedIds, List<ChatRoom> hits) {
        return new ChatRoomCacheLookupResult(
                orderedIds,
                hits,
                List.of()
        );
    }

}
