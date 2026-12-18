package chatroom.adapter.out;

import org.example.chat.chatroom.application.service.PopularChatRoomRefreshService;
import org.example.chat.chatroom.application.properties.PopularChatRoomProperties;
import config.TestRedisConfig;
import org.example.chat.cache.application.port.out.CacheRepairPort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.properties.MyChatRoomProperties;
import org.example.chat.chatroom.application.service.ChatRoomQueryRepairService;
import org.example.chat.chatroom.application.service.ChatRoomQueryService;
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery;
import org.example.chat.chatroom.adapter.out.cache.RedisChatRoomAdapter;
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.redis.failover.CacheFailOpenAspect;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.RedisTestContainerInitializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.context.ContextConfiguration;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;
import static org.example.common.enums.RedisKey.CHAT_ROOM_INFO;
import static org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX;
import static org.example.common.enums.RedisKey.CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataRedisTest(properties = "spring.data.redis.repositories.enabled=false")
@ContextConfiguration(
        classes = {TestBootApplication.class, TestRedisConfig.class, RedisChatRoomFailOpenIntegrationTest.FailOpenConfig.class},
        initializers = RedisTestContainerInitializer.class
)
class RedisChatRoomFailOpenIntegrationTest {

    private static final ChatRoomCategory CATEGORY = ChatRoomCategory.values()[0];
    private static final String FIRST_ROOM = "room-1";
    private static final String SECOND_ROOM = "room-2";
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 12, 0);

    @Autowired
    private RedisChatRoomAdapter adapter;

    @Autowired
    @Qualifier("masterHashRedisTemplate")
    private RedisTemplate<String, String> redis;

    @Autowired
    private RedisConnectionFactory connectionFactory;

    @BeforeEach
    void setUp() {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            connection.serverCommands().flushAll();
        }
    }

    @Test
    @DisplayName("최근 메시지 조회만 실패하면 방 정보는 조회된다")
    void findById_shouldKeepRoomWhenLatestMessageLookupFails() {
        saveRoom(FIRST_ROOM);
        replaceWithString(CHAT_MESSAGE_ORDER.keyFor(FIRST_ROOM));

        Optional<ChatRoom> found = adapter.findById(FIRST_ROOM);

        assertThat(found).hasValueSatisfying(room -> {
            assertThat(room.getId()).isEqualTo(FIRST_ROOM);
            assertThat(room.getTitle()).isEqualTo("방 " + FIRST_ROOM);
            assertThat(room.getLastMsgId()).isEmpty();
            assertThat(room.getLastMsgCreatedAt()).isNull();
        });
    }

    @Test
    @DisplayName("목록에서 방 하나의 조회만 실패하면 인덱스와 정상 방을 유지한다")
    void listPopularRooms_shouldKeepHealthyRoomsWhenOneRoomLookupFails() {
        saveRoom(FIRST_ROOM);
        saveRoom(SECOND_ROOM);
        String indexKey = CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(CATEGORY.name());
        redis.opsForZSet().add(indexKey, FIRST_ROOM, 2);
        redis.opsForZSet().add(indexKey, SECOND_ROOM, 1);
        replaceWithString(CHAT_ROOM_INFO.keyFor(FIRST_ROOM));

        ChatRoomCacheLookupResult result = adapter.listPopularRooms(CATEGORY, 10);

        assertThat(result).isNotNull();
        assertThat(result.orderedIds()).containsExactly(FIRST_ROOM, SECOND_ROOM);
        assertThat(result.hits()).extracting(ChatRoom::getId).containsExactly(SECOND_ROOM);
        assertThat(result.misses()).containsExactly(FIRST_ROOM);
    }

    @Test
    @DisplayName("목록 인덱스를 읽을 수 없으면 인덱스 없음으로 반환한다")
    void roomLists_shouldReturnNoIndexWhenIndexLookupFails() {
        String memberId = "member-1";
        replaceWithString(CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(CATEGORY.name()));
        replaceWithString(CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(memberId));

        assertThat(adapter.listPopularRooms(CATEGORY, 10).hasNoIndex()).isTrue();
        assertThat(adapter.listPopularRoomsAfter(CATEGORY, FIRST_ROOM, 2L, 10).hasNoIndex()).isTrue();
        assertThat(adapter.listLatestActiveRooms(memberId, 10).hasNoIndex()).isTrue();
        assertThat(adapter.listActiveRoomsBefore(memberId, FIRST_ROOM, 2L, 10).hasNoIndex()).isTrue();
    }

    @Test
    @DisplayName("인기 방 인덱스 조회에 실패해도 조회 서비스는 DB 결과를 반환한다")
    void queryService_shouldReturnDatabaseRoomsWhenIndexLookupFails() {
        replaceWithString(CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(CATEGORY.name()));
        ChatRoom room = ChatRoom.create(FIRST_ROOM, "host", "방", "설명", CATEGORY, CREATED_AT);
        ChatRoomPersistencePort persistence = mock(ChatRoomPersistencePort.class);
        when(persistence.listPopularRooms(CATEGORY, 100)).thenReturn(List.of(room));
        CacheRepairPort cacheRepair = mock(CacheRepairPort.class);
        when(cacheRepair.repair(anyString(), any()))
                .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(1).get());
        ChatRoomQueryRepairService repair = new ChatRoomQueryRepairService(
                adapter, persistence, mock(MyChatRoomProperties.class), cacheRepair,
                new PopularChatRoomRefreshService(new PopularChatRoomProperties(100), persistence, adapter),
                new PopularChatRoomProperties(100));
        ChatRoomQueryService query = new ChatRoomQueryService(adapter, persistence, repair);

        assertThat(query.listPopularRooms(ListPopularChatRoomsQuery.firstPage(CATEGORY, 10)))
                .containsExactly(room);
        verify(persistence).listPopularRooms(CATEGORY, 100);
        // 잘못된 타입으로 깨진 목록을 MongoDB 기준으로 다시 만들어, 다음 조회는 캐시에서 읽는다.
        assertThat(adapter.listPopularRooms(CATEGORY, 10).orderedIds()).containsExactly(FIRST_ROOM);
    }

    private void saveRoom(String id) {
        ChatRoom room = ChatRoom.create(id, "host-" + id, "방 " + id, "설명", CATEGORY, CREATED_AT);
        // warmUp 은 없는 인기방 목록을 만들지 않으므로 목록에 직접 넣는다.
        redis.opsForZSet().add(CHAT_ROOM_POPULAR_BY_CATEGORY_INDEX.keyFor(CATEGORY.name()), id, room.popularity());
        adapter.warmUp(room);
    }

    private void replaceWithString(String key) {
        redis.opsForValue().set(key, "wrong-type");
    }

    @TestConfiguration
    @EnableAspectJAutoProxy(proxyTargetClass = true)
    @Import(CacheFailOpenAspect.class)
    static class FailOpenConfig {
    }
}
