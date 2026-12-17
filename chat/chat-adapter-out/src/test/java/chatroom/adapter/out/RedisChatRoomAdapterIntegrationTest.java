package chatroom.adapter.out;

import config.TestRedisConfig;
import org.example.chat.chatroom.adapter.out.cache.RedisChatRoomAdapter;
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.RedisTestContainerInitializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ContextConfiguration;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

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

    @Nested
    @DisplayName("seed / find")
    class SaveFindTest {

        @Test
        @DisplayName("적재 후 findById로 채팅방을 조회할 수 있다")
        void saveAndFindById() {
            // given
            String title = "테스트방";
            String description = "테스트 설명";
            ChatRoom room = newRoom(ROOM_ID, title);

            // when
            seed(room);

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
        @DisplayName("인기방 목록과 함께 적재하면 목록에서 조회된다")
        void saveAndListMostPopular() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");

            // when
            seed(room);

            // then
            ChatRoomCacheLookupResult result = sut.listPopularRooms(category, 10);

            assertThat(result.isAllHit()).isTrue();
            assertThat(result.misses()).isEmpty();
            assertThat(result.hits())
                    .extracting(ChatRoom::getId)
                    .contains(ROOM_ID);
        }
    }

    @Nested
    @DisplayName("warmUp")
    class WarmUpTest {

        @Test
        @DisplayName("warmUp은 채팅방 info를 복구하고, 인기방 목록이 없으면 만들지 않는다")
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

            assertThat(sut.listPopularRooms(category, 10).hasNoIndex()).isTrue();
        }

        @Test
        @DisplayName("인기방 목록이 있으면 warmUp 이 방을 목록에 넣는다")
        void warmUpAddsToExistingPopularIndex() {
            // given
            ChatRoom other = newRoom(ROOM_ID_2, HOST_ID_2, "다른방");
            seed(other);
            ChatRoom room = newRoom(ROOM_ID, "워밍업방");

            // when
            sut.warmUp(room);

            // then
            assertThat(sut.listPopularRooms(category, 10).hits())
                    .extracting(ChatRoom::getId)
                    .containsExactlyInAnyOrder(ROOM_ID, ROOM_ID_2);
        }

        @Test
        @DisplayName("warmUpList는 여러 채팅방 info를 한 번에 적재하고, 인기방 목록이 없으면 만들지 않는다")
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

            assertThat(sut.listPopularRooms(category, 10).hasNoIndex()).isTrue();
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
            seed(roomA, roomB, roomC);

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
            seed(room);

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
    @DisplayName("leave cache cleanup")
    class MemberTest {

        @Test
        @DisplayName("퇴장 뒤 캐시 정리(방 정보 삭제 + 퇴장자 활동 무효화)로 방 정보·읽음 위치·내 방 목록 항목이 모두 지워진다")
        void leaveCacheCleanup() {
            // given
            seed(roomWithMember(ROOM_ID, "테스트방"));
            sut.updateLastReadSeq(ROOM_ID, MEMBER_ID, 10L);
            sut.updateActivityScore(ROOM_ID, MEMBER_ID, 1_717_000_000_000L);

            // when
            sut.invalidateRoom(ROOM_ID, Set.of());
            sut.invalidateMembershipActivity(ROOM_ID, MEMBER_ID);

            // then
            assertThat(sut.findById(ROOM_ID)).isEmpty();
            assertThat(sut.getLastReadSeq(ROOM_ID, MEMBER_ID)).isEmpty();
            assertThat(sut.listLatestActiveRooms(MEMBER_ID, 10).orderedIds()).doesNotContain(ROOM_ID);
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
            seed(room);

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
            seed(room);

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
            seed(room);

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
        @DisplayName("delete는 채팅방 정보, 인기 index, 활동 index를 제거한다")
        void delete() {
            // given
            seed(roomWithMember(ROOM_ID, "삭제방"));

            sut.updateActivityScore(ROOM_ID, HOST_ID, 1_717_000_000_000L);
            sut.updateActivityScore(ROOM_ID, MEMBER_ID, 1_717_000_000_001L);

            assertThat(sut.findById(ROOM_ID)).isPresent();

            // when
            sut.deleteRoom(
                    ROOM_ID,
                    category,
                    "삭제방",
                    Set.of(HOST_ID, MEMBER_ID)
            );

            // then
            assertThat(sut.findById(ROOM_ID)).isEmpty();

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
            seed(room);

            assertThat(sut.findById(ROOM_ID)).isPresent();

            // when
            sut.invalidateRoomInfo(ROOM_ID);

            // then
            assertThat(sut.findById(ROOM_ID)).isEmpty();
        }

        @Test
        @DisplayName("invalidateRoom은 채팅방 info를 지우고 지정한 카테고리 인기방 목록에서 그 방만 뺀다")
        void invalidateRoomDeletesInfoAndRemovesFromPopularIndex() {
            // given
            seed(newRoom(ROOM_ID, "테스트방"), newRoom(ROOM_ID_2, HOST_ID_2, "다른방"));

            // when
            sut.invalidateRoom(ROOM_ID, Set.of(category));

            // then
            assertThat(sut.findById(ROOM_ID)).isEmpty();
            assertThat(sut.findById(ROOM_ID_2)).isPresent();
            assertThat(sut.listPopularRooms(category, 10).orderedIds()).containsExactly(ROOM_ID_2);
        }

        @Test
        @DisplayName("addToPopularIndex는 인기방 목록이 있으면 방을 넣는다")
        void addToPopularIndexAddsWhenIndexExists() {
            // given
            seed(newRoom(ROOM_ID_2, HOST_ID_2, "다른방"));

            // when
            boolean added = sut.addToPopularIndex(ROOM_ID, category, 0.0);

            // then
            assertThat(added).isTrue();
            assertThat(sut.listPopularRooms(category, 10).orderedIds()).containsExactlyInAnyOrder(ROOM_ID, ROOM_ID_2);
        }

        @Test
        @DisplayName("addToPopularIndex는 인기방 목록이 없으면 만들지 않고 false 를 돌려준다")
        void addToPopularIndexSkipsWhenIndexMissing() {
            // when
            boolean added = sut.addToPopularIndex(ROOM_ID, category, 0.0);

            // then
            assertThat(added).isFalse();
            assertThat(sut.listPopularRooms(category, 10).hasNoIndex()).isTrue();
        }

        @Test
        @DisplayName("카테고리 없이 invalidateRoom 하면 인기방 목록은 남긴다")
        void invalidateRoomWithoutCategoryKeepsPopularIndex() {
            // given
            seed(newRoom(ROOM_ID, "테스트방"));

            // when
            sut.invalidateRoom(ROOM_ID, Set.of());

            // then
            assertThat(sut.findById(ROOM_ID)).isEmpty();
            assertThat(sut.listPopularRooms(category, 10).orderedIds()).containsExactly(ROOM_ID);
        }

        @Test
        @DisplayName("info가 invalidate되어도 인덱스에는 남아 있고 misses로 반환된다")
        void listMostPopularMissesWhenInfoInvalidated() {
            // given
            ChatRoom room = newRoom(ROOM_ID, "테스트방");
            seed(room);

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
            seed(room);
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
    @DisplayName("rebuildActiveIndex")
    class RebuildActiveIndexTest {

        @Test
        @DisplayName("내 방 정렬 인덱스를 주어진 방·점수로 통째 재구성한다")
        void rebuildActiveIndex() {
            // given
            seed(newRoom("room-a", "A"), newRoom("room-b", "B"));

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
            seed(newRoom("room-a", "A"), newRoom("room-b", "B"));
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
            seed(newRoom("room-a", "A"));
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

            seed(roomA, roomB, roomC);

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

            seed(roomA, roomB, roomC);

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

    // 인기방 목록을 통째로 만든 뒤 방 info 를 적재한다(목록이 없으면 warmUp 이 목록을 만들지 않으므로).
    private void seed(ChatRoom... rooms) {
        sut.rebuildPopularIndex(category, List.of(rooms));
        sut.warmUpList(List.of(rooms));
    }

    private ChatRoom roomWithMember(String id, String title) {
        return ChatRoom.rehydrate(
                id, HOST_ID, title, "테스트 설명", category,
                Set.of(HOST_ID, MEMBER_ID), 0L, java.time.LocalDateTime.of(2026, 1, 1, 12, 0)
        );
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
