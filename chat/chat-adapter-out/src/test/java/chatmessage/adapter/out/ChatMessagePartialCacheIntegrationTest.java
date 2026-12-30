package chatmessage.adapter.out;

import config.TestMongoConfig;
import config.TestRedisConfig;
import org.bson.types.ObjectId;
import org.example.chat.chatmessage.adapter.out.cache.RedisChatMessageAdapter;
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessageAdapter;
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessageRepository;
import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent;
import org.example.chat.chatmessage.application.mapper.ChatMessagePayloadMapper;
import org.example.chat.chatmessage.application.port.out.ChatMessageMetricsPort;
import org.example.chat.chatmessage.application.service.ChatMessageCommandService;
import org.example.chat.chatmessage.application.service.ChatMessageEventService;
import org.example.chat.cache.application.port.out.CacheRepairPort;
import org.example.chat.chatmessage.application.service.ChatMessageQueryRepairService;
import org.example.chat.chatmessage.application.service.ChatMessageQueryService;
import org.example.chat.chatmessage.application.service.command.ChatMessageSaveCommand;
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery;
import org.example.chat.chatroom.application.port.in.ChatRoomQueryUseCase;
import org.example.common.dto.CursorPage;
import org.example.common.dto.CursorPages;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoom;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomAdapter;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomRepository;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.MongoDBTestContainerInitializer;
import org.example.common.test.testcontainer.RedisTestContainerInitializer;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ContextConfiguration;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * 메시지 캐시에 일부만 있을 때 목록에서 메시지가 빠지지 않는지 실제 MongoDB·Redis 로 확인한다.
 * Kafka·폴러는 띄우지 않고 저장 소비를 직접 호출한다. 페이지 크기는 프론트엔드와 같은 10 이다.
 */
@DataMongoTest
@ImportAutoConfiguration(RedisAutoConfiguration.class)
@ContextConfiguration(
        classes = {TestBootApplication.class, TestMongoConfig.class, TestRedisConfig.class},
        initializers = {MongoDBTestContainerInitializer.class, RedisTestContainerInitializer.class}
)
class ChatMessagePartialCacheIntegrationTest {

    private static final String WRITER_ID = "writer-1";
    private static final int PAGE_SIZE = 10;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private MongoChatMessageRepository messageRepository;

    @Autowired
    private MongoChatRoomRepository roomRepository;

    @Autowired
    private MongoChatRoomAdapter roomAdapter;

    @Autowired
    private RedisChatMessageAdapter messageCache;

    @Autowired
    @Qualifier("masterRedisConnectionFactory")
    private RedisConnectionFactory redisConnectionFactory;

    @Autowired
    @Qualifier("instantClock")
    private Clock clock;

    private ChatMessageCommandService commands;
    private ChatMessageEventService events;
    private ChatMessageQueryService queries;

    private final ObjectId roomId = new ObjectId();

    @BeforeEach
    void setUp() {
        mongoTemplate.getDb().drop();
        clearCache();

        MongoChatMessageAdapter messages = new MongoChatMessageAdapter(messageRepository, clock);
        commands = new ChatMessageCommandService(messages, messageCache, roomAdapter, mock(OutboxEventListPublishPort.class), clock);
        events = new ChatMessageEventService(messages, roomAdapter, mock(DlqEventListPublishPort.class), runningMetrics());

        roomRepository.save(MongoChatRoom.fromDomain(ChatRoom.create(
                roomId.toHexString(), WRITER_ID, "부분 캐시방", "설명", ChatRoomCategory.values()[0], LocalDateTime.of(2026, 1, 1, 12, 0))));

        ChatRoomQueryUseCase rooms = mock(ChatRoomQueryUseCase.class);
        given(rooms.getRoom(roomId.toHexString())).willAnswer(invocation -> roomAdapter.findById(roomId.toHexString()).orElseThrow());
        CacheRepairPort repair = new CacheRepairPort() {
            @Override
            public <T> T repair(String key, Supplier<T> recheckAndLoad) {
                return recheckAndLoad.get();
            }
        };
        queries = new ChatMessageQueryService(messageCache, new ChatMessageQueryRepairService(messageCache, messages, repair), rooms);
    }

    @Test
    @DisplayName("캐시가 빈 방에 한 건을 보내도 첫 화면에 이전 메시지가 있고 hasNext 가 true 다")
    void sendToColdRoomStillListsPreviousMessages() {
        List<String> ids = sendMany(30);
        clearCache();

        ids.add(send("new"));

        CursorPage<ChatMessage> page = page(null);
        assertThat(page.items()).extracting(ChatMessage::getId).containsExactlyElementsOf(newestFirst(ids).subList(0, PAGE_SIZE));
        assertThat(page.hasNext()).isTrue();
    }

    @Test
    @DisplayName("캐시가 빈 방을 조회만 해도 스크롤로 첫 메시지까지 모두 볼 수 있다")
    void scrollFromColdRoomReachesFirstMessage() {
        List<String> ids = sendMany(35);
        clearCache();

        List<String> seen = new ArrayList<>();
        CursorPage<ChatMessage> page = page(null);
        page.items().forEach(message -> seen.add(message.getId()));
        while (page.hasNext()) {
            page = page(page.items().get(page.items().size() - 1));
            page.items().forEach(message -> seen.add(message.getId()));
        }

        assertThat(seen).containsExactlyElementsOf(newestFirst(ids));
    }

    @Test
    @DisplayName("캐시가 빈 방에 보낸 메시지는 본문이 저장되기 전에도 이전 메시지와 함께 보인다")
    void pendingMessageIsListedWithStoredMessages() {
        List<String> ids = sendMany(3);
        clearCache();
        ChatMessageSaveCommand pending = new ChatMessageSaveCommand(new ObjectId().toHexString(), roomId.toHexString(), WRITER_ID, "pending", null);

        commands.save(pending);

        ids.add(pending.messageId());
        CursorPage<ChatMessage> page = page(null);
        assertThat(page.items()).extracting(ChatMessage::getId).containsExactlyElementsOf(newestFirst(ids));
        assertThat(page.hasNext()).isFalse();
    }

    /** 컨트롤러와 같은 방식으로 한 건 더 읽어 hasNext 를 정한다. */
    private CursorPage<ChatMessage> page(ChatMessage cursor) {
        ListChatMessagesQuery query = cursor == null
                ? ListChatMessagesQuery.firstPage(roomId.toHexString(), WRITER_ID, PAGE_SIZE + 1)
                : ListChatMessagesQuery.prevPage(roomId.toHexString(), WRITER_ID, cursor.getId(), cursor.createdAtEpochMillis(), PAGE_SIZE + 1);
        return CursorPages.from(queries.listMessages(query), PAGE_SIZE, Function.identity());
    }

    private List<String> sendMany(int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(send(String.valueOf(i)));
        }
        return ids;
    }

    private String send(String content) {
        ChatMessageSaveCommand command = new ChatMessageSaveCommand(new ObjectId().toHexString(), roomId.toHexString(), WRITER_ID, content, null);
        commands.save(command);
        ChatMessage stored = ChatMessage.create(command.messageId(), command.roomId(), WRITER_ID, content, clock.nowLocalDateTime());
        events.handleBatch(List.of(new ChatMessagePersistEvent(ChatMessagePayloadMapper.fromDomain(stored))), "tx");
        return command.messageId();
    }

    private void clearCache() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            connection.serverCommands().flushAll();
        }
    }

    private static List<String> newestFirst(List<String> ids) {
        List<String> reversed = new ArrayList<>(ids);
        Collections.reverse(reversed);
        return reversed;
    }

    private static ChatMessageMetricsPort runningMetrics() {
        return mock(ChatMessageMetricsPort.class, invocation -> {
            for (Object argument : invocation.getArguments()) {
                if (argument instanceof Runnable action) {
                    action.run();
                }
            }
            return null;
        });
    }
}
