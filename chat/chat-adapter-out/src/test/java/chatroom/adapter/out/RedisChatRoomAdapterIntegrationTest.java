package chatroom.adapter.out;

import config.TestRedisConfig;
import org.example.chat.chatroom.adapter.out.cache.RedisChatRoomAdapter;
import org.example.chat.chatroom.application.event.ChatRoomDeletedEvent;
import org.example.chat.chatroom.application.event.ChatRoomLeavedEvent;
import org.example.chat.chatroom.application.port.in.ChatRoomQueryUseCase;
import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.service.ChatRoomCommandService;
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.test.config.TestBootApplication;
import org.example.common.time.Clock;
import org.example.common.test.testcontainer.RedisTestContainerInitializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ContextConfiguration;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataRedisTest(properties = {"spring.data.redis.repositories.enabled=false"})
@ContextConfiguration(
        classes = {TestBootApplication.class, TestRedisConfig.class},
        initializers = RedisTestContainerInitializer.class
)
class RedisChatRoomAdapterIntegrationTest {

    @Autowired
    private RedisChatRoomAdapter sut;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    private final String ROOM_ID = "room-1";
    private final String ROOM_ID_2 = "room-2";
    private final String HOST_ID = "host-1";
    private final String HOST_ID_2 = "host-2";
    private final String MEMBER_ID = "member-1";
    private final ChatRoomCategory category = ChatRoomCategory.values()[0];

    @BeforeEach
    void setUp() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            connection.serverCommands().flushAll();
        }
    }

    @Test
    @DisplayName("두 멤버가 같은 방 상태를 읽고 동시에 퇴장해도 방이 삭제된다")
    void leave_shouldDeleteRoomAfterConcurrentDepartures() throws Exception {
        sut.save(newRoom(ROOM_ID, "동시 퇴장방"));
        sut.joinMembership(ROOM_ID, MEMBER_ID);
        CountDownLatch bothRead = new CountDownLatch(2);
        ChatRoomQueryUseCase query = mock(ChatRoomQueryUseCase.class);
        when(query.getRoom(ROOM_ID)).thenAnswer(invocation -> {
            ChatRoom room = sut.findById(ROOM_ID).orElseThrow();
            bothRead.countDown();
            if (!bothRead.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("두 퇴장 요청이 방을 읽지 못했다");
            }
            return room;
        });
        OutboxEventListPublishPort outbox = mock(OutboxEventListPublishPort.class);
        ChatRoomCommandService commands = new ChatRoomCommandService(
                sut, mock(ChatRoomPersistencePort.class), query, mock(ChatRoomIdGeneratorPort.class), outbox, mock(Clock.class)
        );

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = executor.submit(() -> commands.leave(ROOM_ID, HOST_ID));
            Future<?> second = executor.submit(() -> commands.leave(ROOM_ID, MEMBER_ID));
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(sut.findById(ROOM_ID))
                .withFailMessage("두 퇴장 후 방이 삭제되어야 합니다. 남은 멤버: %s",
                        sut.findById(ROOM_ID).map(ChatRoom::getMemberIds).orElse(Set.of()))
                .isEmpty();
        ArgumentCaptor<AbstractOutboxEventList> events = ArgumentCaptor.forClass(AbstractOutboxEventList.class);
        verify(outbox, times(2)).publish(events.capture());
        assertThat(events.getAllValues().stream()
                .flatMap(list -> list.getEventList().stream())
                .map(Object::getClass)
                .toList()).containsExactlyInAnyOrder(ChatRoomLeavedEvent.class, ChatRoomDeletedEvent.class);
    }

    @Nested
    @DisplayName("save / find")
    class SaveFindTest {

        @Test
        @DisplayName("save 후 findById로 채팅방을 조회할 수 있다")
        void saveAndFindById() {
            // given
            String title = "테스트방";
            String description = "테스트 설명";
            ChatRoom room = newRoom(ROOM_ID, title);

            // when
            sut.save(room);

            // then
            Optional<ChatRoom> found = sut.findById(ROOM_ID);

            assertThat(found).isPresent();

            ChatRoom actual = found.get();

            assertThat(actual.getId()).isEqualTo(ROOM_ID);
            assertThat(actual.getHostId()).isEqualTo(HOST_ID);
            assertThat(actual.getTitle()).isEqualTo(title);
            assertThat(actual.getDescription()).isEqualTo(description);
            assertThat(actual.getCategory()).isEqualTo(category);
            assertThat(actual.getMsgCnt()).isEqualTo(0L);
            assertThat(actual.getLastMsgSeq()).isEqualTo(0L);
            assertThat(actual.getMemberIds()).containsExactlyInAnyOrder(HOST_ID);
        }

        @Test
        @DisplayName("save 후 title unique index에 title이 저장된다")
        void saveAndExistsByTitle() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");

            // when
            sut.save(room);

            // then
            Optional<Boolean> exists = sut.existsByTitle("테스트방");

            assertThat(exists).contains(true);
        }

        @Test
        @DisplayName("save 후 인기 채팅방 목록에서 조회된다")
        void saveAndListMostPopular() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");

            // when
            sut.save(room);

            // then
            ChatRoomCacheLookupResult result = sut.listPopularRooms(category, 10);

            assertThat(result.isAllHit()).isTrue();
            assertThat(result.misses()).isEmpty();
            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);
        }

        @Test
        @DisplayName("다른 채팅방이 같은 title로 save되면 실패한다")
        void saveDuplicateTitleDifferentRoomFails() {
            // given
            ChatRoom room1 = newRoom(ROOM_ID, HOST_ID, "중복제목");
            ChatRoom room2 = newRoom(ROOM_ID_2, HOST_ID_2, "중복제목");

            sut.save(room1);

            // when & then
            assertThatThrownBy(() -> sut.save(room2))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("chatroom save() failed");
        }

        @Test
        @DisplayName("같은 채팅방이 같은 title로 다시 save되면 멱등적으로 성공한다")
        void saveSameRoomSameTitleIsIdempotent() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");

            sut.save(room);

            // when
            sut.save(room);

            // then
            Optional<ChatRoom> found = sut.findById(ROOM_ID);

            assertThat(found).isPresent();
            assertThat(found.get().getTitle()).isEqualTo("테스트방");
        }
    }

    @Nested
    @DisplayName("warmUp")
    class WarmUpTest {

        @Test
        @DisplayName("warmUp은 채팅방 info, title index, popular index를 복구한다")
        void warmUp() {
            // given
            ChatRoom room = ChatRoom.rehydrate(
                    ROOM_ID, HOST_ID, "워밍업방", "워밍업 설명", category,
                    Set.of(HOST_ID, MEMBER_ID), 12L, 17L, java.time.LocalDateTime.now()
            );

            // when
            sut.warmUp(room);

            // then
            ChatRoom found = sut.findById(ROOM_ID).orElseThrow();

            assertThat(found.getId()).isEqualTo(ROOM_ID);
            assertThat(found.getTitle()).isEqualTo("워밍업방");
            assertThat(found.getDescription()).isEqualTo("워밍업 설명");
            assertThat(found.getMemberIds()).containsExactlyInAnyOrder(HOST_ID, MEMBER_ID);
            assertThat(found.getMsgCnt()).isEqualTo(12L);
            assertThat(found.getLastMsgSeq()).isEqualTo(17L);

            assertThat(sut.existsByTitle("워밍업방")).contains(true);

            ChatRoomCacheLookupResult result = sut.listPopularRooms(category, 10);

            assertThat(result.isAllHit()).isTrue();
            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);
        }

        @Test
        @DisplayName("warmUpList는 여러 채팅방을 한 번에 캐시에 적재한다")
        void warmUpList() {
            // given
            ChatRoom room1 = ChatRoom.rehydrate(
                    "room-1", "host-1", "방1", "설명1", category,
                    Set.of("host-1"), 10L, java.time.LocalDateTime.now()
            );

            ChatRoom room2 = ChatRoom.rehydrate(
                    "room-2", "host-2", "방2", "설명2", category,
                    Set.of("host-2"), 20L, java.time.LocalDateTime.now()
            );

            // when
            sut.warmUpList(List.of(room1, room2));

            // then
            assertThat(sut.findById("room-1")).get()
                    .extracting(ChatRoom::getLastMsgSeq)
                    .isEqualTo(10L);
            assertThat(sut.findById("room-2")).get()
                    .extracting(ChatRoom::getLastMsgSeq)
                    .isEqualTo(20L);

            assertThat(sut.existsByTitle("방1")).contains(true);
            assertThat(sut.existsByTitle("방2")).contains(true);

            ChatRoomCacheLookupResult result = sut.listPopularRooms(category, 10);

            assertThat(result.isAllHit()).isTrue();
            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .contains("room-1", "room-2");
        }
    }

    @Nested
    @DisplayName("rebuildPopularIndex")
    class RebuildPopularIndexTest {

        @Test
        @DisplayName("category zset를 DEL 후 후보만 msgCnt 스코어로 재구축한다(빠진 방은 제거)")
        void rebuildPopularIndex_replacesZsetWithCandidatesOrderedByScore() {
            // given: A(5)/B(20)/C(10)를 먼저 적재(zset+info)
            ChatRoom roomA = popularRoom("room-a", "방A", 5L);
            ChatRoom roomB = popularRoom("room-b", "방B", 20L);
            ChatRoom roomC = popularRoom("room-c", "방C", 10L);
            sut.warmUpList(List.of(roomA, roomB, roomC));

            // when: B, C만으로 재구축
            sut.rebuildPopularIndex(category, List.of(roomB, roomC));

            // then: A는 zset에서 빠지고, B(20) > C(10) 순서로만 남는다
            ChatRoomCacheLookupResult result = sut.listPopularRooms(category, 10);

            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .containsExactly("room-b", "room-c");
        }

        @Test
        @DisplayName("후보가 비면 category zset를 비운다")
        void rebuildPopularIndex_clearsZsetWhenNoCandidate() {
            // given
            ChatRoom room = popularRoom("room-a", "방A", 5L);
            sut.warmUpList(List.of(room));

            // when
            sut.rebuildPopularIndex(category, List.of());

            // then
            ChatRoomCacheLookupResult result = sut.listPopularRooms(category, 10);

            assertThat(result.hits()).isEmpty();
        }

        private ChatRoom popularRoom(String id, String title, long msgCnt) {
            return ChatRoom.rehydrate(
                    id, HOST_ID, title, "설명", category,
                    Set.of(HOST_ID), msgCnt, java.time.LocalDateTime.now()
            );
        }
    }

    @Nested
    @DisplayName("update")
    class UpdateTest {

        @Test
        @DisplayName("title이 없는 update는 hash 정보만 갱신한다")
        void updateWithoutTitle() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            // when
            sut.updateRoom(
                    ROOM_ID,
                    Map.of("description", "수정된 설명"),
                    null
            );

            // then
            ChatRoom found = sut.findById(ROOM_ID).orElseThrow();

            assertThat(found.getTitle()).isEqualTo("테스트방");
            assertThat(found.getDescription()).isEqualTo("수정된 설명");
            assertThat(sut.existsByTitle("테스트방")).contains(true);
        }

        @Test
        @DisplayName("title이 있는 update는 title unique index와 hash를 함께 갱신한다")
        void updateWithTitle() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "기존제목");
            sut.save(room);

            // when
            sut.updateRoom(
                    ROOM_ID,
                    Map.of(
                            "title", "수정제목",
                            "description", "수정된 설명"
                    ),
                    "기존제목"
            );

            // then
            ChatRoom found = sut.findById(ROOM_ID).orElseThrow();

            assertThat(found.getTitle()).isEqualTo("수정제목");
            assertThat(found.getDescription()).isEqualTo("수정된 설명");

            assertThat(sut.existsByTitle("기존제목")).contains(false);
            assertThat(sut.existsByTitle("수정제목")).contains(true);
        }

        @Test
        @DisplayName("이미 사용 중인 title로 update하면 실패한다")
        void updateDuplicateTitleFails() {
            // given
            ChatRoom room1 = newRoom(ROOM_ID, HOST_ID, "기존제목");
            ChatRoom room2 = newRoom(ROOM_ID_2, HOST_ID_2, "이미있는제목");

            sut.save(room1);
            sut.save(room2);

            // when & then
            assertThatThrownBy(() ->
                    sut.updateRoom(
                            ROOM_ID,
                            Map.of("title", "이미있는제목"),
                            "기존제목"
                    )
            )
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("chatroom update() failed");
        }
    }

    @Nested
    @DisplayName("join / leave")
    class MemberTest {

        @Test
        @DisplayName("join을 호출하면 memberIds에 멤버가 추가된다")
        void join() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            // when
            sut.joinMembership(ROOM_ID, MEMBER_ID);

            // then
            ChatRoom found = sut.findById(ROOM_ID).orElseThrow();

            assertThat(found.getMemberIds())
                    .containsExactlyInAnyOrder(HOST_ID, MEMBER_ID);
        }

        @Test
        @DisplayName("같은 멤버를 여러 번 join해도 중복 추가되지 않는다")
        void joinIdempotent() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            // when
            sut.joinMembership(ROOM_ID, MEMBER_ID);
            sut.joinMembership(ROOM_ID, MEMBER_ID);

            // then
            ChatRoom found = sut.findById(ROOM_ID).orElseThrow();

            assertThat(found.getMemberIds())
                    .containsExactlyInAnyOrder(HOST_ID, MEMBER_ID);
        }

        @Test
        @DisplayName("leave를 호출하면 memberIds에서 멤버가 제거되고 활동 캐시도 제거된다")
        void leave() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);
            sut.joinMembership(ROOM_ID, MEMBER_ID);

            sut.updateLastReadSeq(ROOM_ID, MEMBER_ID, 10L);
            sut.updateActivityScore(ROOM_ID, MEMBER_ID, 1_717_000_000_000L);

            assertThat(sut.getLastReadSeq(ROOM_ID, MEMBER_ID)).contains(10L);
            assertThat(sut.listLatestActiveRooms(MEMBER_ID, 10).hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);

            // when
            var remainingCount = sut.leaveMembership(ROOM_ID, MEMBER_ID);

            // then
            assertThat(remainingCount).hasValue(1L);
            assertThat(sut.leaveMembership(ROOM_ID, MEMBER_ID)).isEmpty();

            ChatRoom found = sut.findById(ROOM_ID).orElseThrow();

            assertThat(found.getMemberIds()).containsExactly(HOST_ID);
            assertThat(sut.getLastReadSeq(ROOM_ID, MEMBER_ID)).isEmpty();
            assertThat(sut.listLatestActiveRooms(MEMBER_ID, 10).hits())
                    .extracting(ChatRoom::getId)
                    .doesNotContain(ROOM_ID);
        }
    }

    @Nested
    @DisplayName("active / activity invalidate")
    class ActivityTest {

        @Test
        @DisplayName("updateLastRead 후 getLastMsgSeq로 마지막 읽은 seq를 조회할 수 있다")
        void updateLastRead() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            // when
            sut.updateLastReadSeq(ROOM_ID, HOST_ID, 15L);

            // then
            assertThat(sut.getLastReadSeq(ROOM_ID, HOST_ID)).contains(15L);
        }

        @Test
        @DisplayName("updateRecentScore 후 최근 활동 채팅방 목록에서 조회된다")
        void updateRecentScore() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            // when
            sut.updateActivityScore(ROOM_ID, HOST_ID, 1_717_000_000_000L);

            // then
            ChatRoomCacheLookupResult result = sut.listLatestActiveRooms(HOST_ID, 10);

            assertThat(result.isAllHit()).isTrue();
            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);
        }

        @Test
        @DisplayName("invalidateActivity는 lastRead와 recent index를 제거한다")
        void invalidateActivity() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            sut.updateLastReadSeq(ROOM_ID, HOST_ID, 10L);
            sut.updateActivityScore(ROOM_ID, HOST_ID, 1_717_000_000_000L);

            // when
            sut.invalidateMembershipActivity(ROOM_ID, HOST_ID);

            // then
            assertThat(sut.getLastReadSeq(ROOM_ID, HOST_ID)).isEmpty();
            assertThat(sut.listLatestActiveRooms(HOST_ID, 10).hits())
                    .extracting(ChatRoom::getId)
                    .doesNotContain(ROOM_ID);
        }
    }

    @Nested
    @DisplayName("delete / invalidate")
    class DeleteInvalidateTest {

        @Test
        @DisplayName("delete는 채팅방 정보, title index, 인기 index, 활동 index를 제거한다")
        void delete() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "삭제방");
            sut.save(room);
            sut.joinMembership(ROOM_ID, MEMBER_ID);

            sut.updateActivityScore(ROOM_ID, HOST_ID, 1_717_000_000_000L);
            sut.updateActivityScore(ROOM_ID, MEMBER_ID, 1_717_000_000_001L);

            assertThat(sut.findById(ROOM_ID)).isPresent();
            assertThat(sut.existsByTitle("삭제방")).contains(true);

            // when
            sut.deleteRoom(
                    ROOM_ID,
                    category,
                    "삭제방",
                    Set.of(HOST_ID, MEMBER_ID)
            );

            // then
            assertThat(sut.findById(ROOM_ID)).isEmpty();
            assertThat(sut.existsByTitle("삭제방")).contains(false);

            assertThat(sut.listPopularRooms(category, 10).hits())
                    .extracting(ChatRoom::getId)
                    .doesNotContain(ROOM_ID);

            assertThat(sut.listLatestActiveRooms(HOST_ID, 10).hits())
                    .extracting(ChatRoom::getId)
                    .doesNotContain(ROOM_ID);

            assertThat(sut.listLatestActiveRooms(MEMBER_ID, 10).hits())
                    .extracting(ChatRoom::getId)
                    .doesNotContain(ROOM_ID);
        }

        @Test
        @DisplayName("invalidateInfo는 채팅방 info hash를 제거한다")
        void invalidateInfo() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            assertThat(sut.findById(ROOM_ID)).isPresent();

            // when
            sut.invalidateRoomInfo(ROOM_ID);

            // then
            assertThat(sut.findById(ROOM_ID)).isEmpty();
        }

        @Test
        @DisplayName("info가 invalidate되어도 인덱스에는 남아 있고 misses로 반환된다")
        void listMostPopularMissesWhenInfoInvalidated() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);

            assertThat(sut.listPopularRooms(category, 10).hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);

            // when
            sut.invalidateRoomInfo(ROOM_ID);

            // then
            ChatRoomCacheLookupResult result = sut.listPopularRooms(category, 10);

            assertThat(result.orderedIds()).contains(ROOM_ID);
            assertThat(result.hits()).isEmpty();
            assertThat(result.misses()).contains(ROOM_ID);
        }

        @Test
        @DisplayName("활동 인덱스는 남아 있는데 info가 없으면 misses로 반환된다")
        void listLatestActiveMissesWhenInfoInvalidated() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            sut.save(room);
            sut.updateActivityScore(ROOM_ID, HOST_ID, 1_717_000_000_000L);

            assertThat(sut.listLatestActiveRooms(HOST_ID, 10).hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);

            // when
            sut.invalidateRoomInfo(ROOM_ID);

            // then
            ChatRoomCacheLookupResult result = sut.listLatestActiveRooms(HOST_ID, 10);

            assertThat(result.orderedIds()).contains(ROOM_ID);
            assertThat(result.hits()).isEmpty();
            assertThat(result.misses()).contains(ROOM_ID);
        }
    }

    @Nested
    @DisplayName("recoverUpdate")
    class RecoverUpdateTest {

        @Test
        @DisplayName("recoverUpdate는 채팅방 hash, title index, popular index를 복구한다")
        void recoverUpdate() {
            // given
            ChatRoom oldRoom = newRoom(ROOM_ID, "기존제목");
            sut.save(oldRoom);

            ChatRoom recovered = ChatRoom.rehydrate(
                    ROOM_ID, HOST_ID, "복구제목", "복구된 설명", category,
                    Set.of(HOST_ID, MEMBER_ID), 7L, oldRoom.getCreatedAt()
            );

            // when
            sut.recoverRoomUpdate(recovered, "기존제목");

            // then
            ChatRoom found = sut.findById(ROOM_ID).orElseThrow();

            assertThat(found.getTitle()).isEqualTo("복구제목");
            assertThat(found.getDescription()).isEqualTo("복구된 설명");
            assertThat(found.getMemberIds()).containsExactlyInAnyOrder(HOST_ID, MEMBER_ID);
            assertThat(found.getMsgCnt()).isEqualTo(7L);

            assertThat(sut.existsByTitle("기존제목")).contains(false);
            assertThat(sut.existsByTitle("복구제목")).contains(true);

            assertThat(sut.listPopularRooms(category, 10).hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);
        }
    }

    @Nested
    @DisplayName("rebuildActiveIndex")
    class RebuildActiveIndexTest {

        @Test
        @DisplayName("내 방 정렬 인덱스를 주어진 방·점수로 통째 재구성한다")
        void rebuildActiveIndex() {
            // given
            sut.save(newRoom("room-a", "A"));
            sut.save(newRoom("room-b", "B"));

            // when
            sut.rebuildActiveIndex(MEMBER_ID, Map.of("room-a", 300L, "room-b", 100L));

            // then: score 내림차순
            assertThat(sut.listLatestActiveRooms(MEMBER_ID, 10).orderedIds())
                    .containsExactly("room-a", "room-b");
        }

        @Test
        @DisplayName("재구성 전 항목은 남지 않는다")
        void rebuildActiveIndexReplacesExisting() {
            // given
            sut.save(newRoom("room-a", "A"));
            sut.save(newRoom("room-b", "B"));
            sut.updateActivityScore("room-a", MEMBER_ID, 999L);

            // when
            sut.rebuildActiveIndex(MEMBER_ID, Map.of("room-b", 100L));

            // then
            assertThat(sut.listLatestActiveRooms(MEMBER_ID, 10).orderedIds())
                    .containsExactly("room-b");
        }

        @Test
        @DisplayName("빈 목록으로 재구성하면 인덱스가 비워진다")
        void rebuildActiveIndexWithEmpty() {
            // given
            sut.save(newRoom("room-a", "A"));
            sut.updateActivityScore("room-a", MEMBER_ID, 999L);

            // when
            sut.rebuildActiveIndex(MEMBER_ID, Map.of());

            // then
            assertThat(sut.listLatestActiveRooms(MEMBER_ID, 10).orderedIds()).isEmpty();
        }
    }

    @Nested
    @DisplayName("pagination")
    class PaginationTest {

        @Test
        @DisplayName("listNextPopular는 같은 popularity에서 lastId보다 작은 id를 우선 조회한다")
        void listNextPopular() {
            // given
            ChatRoom roomA = newRoom("room-a", "A");
            ChatRoom roomB = newRoom("room-b", "B");
            ChatRoom roomC = newRoom("room-c", "C");

            sut.save(roomA);
            sut.save(roomB);
            sut.save(roomC);

            // when
            ChatRoomCacheLookupResult result =
                    sut.listPopularRoomsAfter(category, "room-c", 0L, 2);

            // then
            assertThat(result.isAllHit()).isTrue();
            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .contains("room-b", "room-a");
        }

        @Test
        @DisplayName("listActiveBefore는 같은 score에서 lastId보다 작은 id를 우선 조회한다")
        void listActiveBefore() {
            // given
            ChatRoom roomA = newRoom("room-a", "A");
            ChatRoom roomB = newRoom("room-b", "B");
            ChatRoom roomC = newRoom("room-c", "C");

            sut.save(roomA);
            sut.save(roomB);
            sut.save(roomC);

            sut.updateActivityScore("room-a", HOST_ID, 1000L);
            sut.updateActivityScore("room-b", HOST_ID, 1000L);
            sut.updateActivityScore("room-c", HOST_ID, 1000L);

            // when
            ChatRoomCacheLookupResult result =
                    sut.listActiveRoomsBefore(HOST_ID, "room-c", 1000L, 2);

            // then
            assertThat(result.isAllHit()).isTrue();
            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .contains("room-b", "room-a");
        }
    }

    private ChatRoom newRoom(String id, String title) {
        return newRoom(id, HOST_ID, title);
    }

    private ChatRoom newRoom(String id, String hostId, String title) {
        return ChatRoom.create(
                id,
                hostId,
                title,
                "테스트 설명",
                category,
                java.time.LocalDateTime.of(2026, 1, 1, 12, 0)
        );
    }
}
