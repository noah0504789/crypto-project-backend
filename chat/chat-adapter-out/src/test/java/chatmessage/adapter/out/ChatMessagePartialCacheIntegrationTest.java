package chatmessage.adapter.out;

import org.example.chat.chatmessage.application.event.ChatMessageCacheRefillEvent;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.service.ChatMessageCacheRefillService;
import org.example.chat.chatmessage.adapter.out.scheduler.ChatMessageScheduler;
import org.example.chat.infra.properties.ChatCacheProperties;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.example.common.enums.RedisKey;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import java.nio.charset.StandardCharsets;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;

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
    @Qualifier("masterHashRedisTemplate")
    private RedisTemplate<String, String> redisTemplate;

    @Autowired
    @Qualifier("removeExpiredChatMessages_lua")
    private RedisScript<Long> removeExpiredChatMessages_lua;

    @Autowired
    @Qualifier("instantClock")
    private Clock clock;

    private ChatMessageCommandService commands;
    private ChatMessageEventService events;
    private ChatMessageQueryService queries;
    private ChatMessageCacheRefillService refills;
    private ChatMessageCachePort commandCache;

    private final OutboxEventListPublishPort outbox = mock(OutboxEventListPublishPort.class);
    private final DlqEventListPublishPort dlq = mock(DlqEventListPublishPort.class);

    private final ObjectId roomId = new ObjectId();

    @BeforeEach
    void setUp() {
        mongoTemplate.getDb().drop();
        clearCache();

        commandCache = mock(ChatMessageCachePort.class, delegatesTo(messageCache));
        MongoChatMessageAdapter messages = new MongoChatMessageAdapter(messageRepository, clock);
        commands = new ChatMessageCommandService(messages, commandCache, roomAdapter, outbox, clock,
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
        events = new ChatMessageEventService(messages, roomAdapter, mock(DlqEventListPublishPort.class), runningMetrics());

        refills = new ChatMessageCacheRefillService(messages, roomAdapter, messageCache, dlq);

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

        assertThat(scrollAll(PAGE_SIZE)).containsExactlyElementsOf(newestFirst(ids));
    }

    @Test
    @DisplayName("캐시가 빈 방에 보낸 메시지는 본문이 저장되기 전에도 이전 메시지와 함께 보인다")
    void pendingMessageIsListedWithStoredMessages() {
        List<String> ids = sendMany(3);
        clearCache();
        ChatMessageSaveCommand pending = command("pending");

        commands.save(pending);

        ids.add(pending.messageId());
        CursorPage<ChatMessage> page = page(null);
        assertThat(page.items()).extracting(ChatMessage::getId).containsExactlyElementsOf(newestFirst(ids));
        assertThat(page.hasNext()).isFalse();
    }

    @Test
    @DisplayName("중간 메시지의 캐시 저장이 실패해도 본문이 저장되기 전에 채우기 이벤트로 목록에 돌아온다")
    void refillsMiddleMessageBeforePersist() {
        cacheRoomInfo();
        List<String> ids = sendMany(10);
        ChatMessageSaveCommand missed = command("missed");
        ChatMessageCacheRefillEvent refill = saveWithCacheFailure(missed);
        ids.add(missed.messageId());
        ids.addAll(sendMany(3));
        assertThat(page(null).items()).extracting(ChatMessage::getId).doesNotContain(missed.messageId());

        refills.handle(refill, "tx");
        refills.handle(refill, "tx");

        assertThat(page(null).items()).extracting(ChatMessage::getId)
                .containsExactlyElementsOf(newestFirst(ids).subList(0, PAGE_SIZE));
        assertThat(cachedMessageCount()).isEqualTo("14");
    }

    @Test
    @DisplayName("본문이 이미 저장된 메시지를 채우면 방 정보 캐시를 지워 메시지 수를 두 번 세지 않는다")
    void refillAfterPersistDropsRoomInfo() {
        cacheRoomInfo();
        sendMany(3);
        assertThat(cachedMessageCount()).isEqualTo("3");
        ChatMessageSaveCommand missed = command("missed");
        ChatMessageCacheRefillEvent refill = saveWithCacheFailure(missed);
        events.handleBatch(List.of(new ChatMessagePersistEvent(refill.getPayload())), "tx");

        refills.handle(refill, "tx");

        assertThat(messageCache.listLatestMessages(roomId.toHexString(), PAGE_SIZE)).extracting(ChatMessage::getId).contains(missed.messageId());
        assertThat(cachedMessageCount()).isNull();
        assertThat(roomAdapter.findById(roomId.toHexString()).orElseThrow().getMsgCnt()).isEqualTo(4L);
    }

    @Test
    @DisplayName("캐시에 삭제 표식이 없어도 MongoDB 에서 취소된 메시지는 다시 채우지 않는다")
    void doesNotRefillCancelledMessage() {
        ChatMessageSaveCommand missed = command("missed");
        ChatMessageCacheRefillEvent refill = saveWithCacheFailure(missed);
        commands.hardDelete(missed.messageId(), missed.roomId());
        clearCache();

        refills.handle(refill, "tx");

        assertThat(messageCache.listLatestMessages(roomId.toHexString(), PAGE_SIZE)).isEmpty();
    }

    @Test
    @DisplayName("7일 정리 뒤에도 첫 화면은 최신 메시지로 시작하고 끝까지 스크롤하면 모든 메시지가 나온다")
    void cleanupDoesNotHideLatestMessages() {
        List<String> ids = sendMany(21);
        clearCache();
        page(null, 20);
        ids.addAll(sendMany(29));

        cleanUpAt(clock.now().plus(Duration.ofDays(8)));

        CursorPage<ChatMessage> firstPage = page(null, 20);
        assertThat(firstPage.items()).extracting(ChatMessage::getId).containsExactlyElementsOf(newestFirst(ids).subList(0, 20));
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(scrollAll(20)).containsExactlyElementsOf(newestFirst(ids));
    }

    @ParameterizedTest(name = "{0}~{1}번만 오래전에 읽음")
    @CsvSource({"26, 35", "36, 50", "1, 25"})
    @DisplayName("페이지마다 읽은 시각이 달라도 정리 뒤 중간이 비지 않는다")
    void cleanupLeavesNoGap(int expiredFrom, int expiredTo) {
        List<String> ids = sendMany(50);
        Instant now = clock.now();
        recordAccess(ids, now);
        recordAccess(ids.subList(expiredFrom - 1, expiredTo), now.minus(Duration.ofDays(8)));

        cleanUpAt(now);

        List<String> cached = cachedMessageIds();
        assertThat(cached).containsExactlyElementsOf(ids.subList(ids.size() - cached.size(), ids.size()));
        assertThat(cached).hasSize(expiredFrom == 1 ? 25 : 50);
        assertThat(scrollAll(20)).containsExactlyElementsOf(newestFirst(ids));
    }

    @Test
    @DisplayName("7일 넘게 읽지 않은 방은 조회로만 채워진 메시지까지 캐시에서 모두 지운다")
    void cleanupEmptiesUnreadRoom() {
        sendMany(30);
        clearCache();
        page(null);

        cleanUpAt(clock.now().plus(Duration.ofDays(8)));

        assertThat(redisTemplate.hasKey(RedisKey.CHAT_MESSAGE_ORDER.keyFor(roomId.toHexString()))).isFalse();
        assertThat(redisTemplate.hasKey(RedisKey.CHAT_MESSAGE_BODY.keyFor(roomId.toHexString()))).isFalse();
        assertThat(redisTemplate.hasKey(RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId.toHexString()))).isFalse();
    }

    @Test
    @DisplayName("배포 전에 접근 기록 없이 채워진 메시지는 지우고, 캐시에만 있는 저장 대기 메시지는 남긴다")
    void cleanupRemovesUnrecordedMessagesButKeepsPending() {
        sendMany(5);
        redisTemplate.delete(RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId.toHexString()));
        ChatMessageSaveCommand pending = command("pending");
        commands.save(pending);

        cleanUpAt(clock.now());

        assertThat(cachedMessageIds()).containsExactly(pending.messageId());
        assertThat(page(null).items()).hasSize(6);
    }

    @Test
    @DisplayName("한 번에 지우는 묶음보다 만료 메시지가 많아도 모두 지우고 최근 메시지만 남긴다")
    void cleanupRemovesMoreThanOneBatch() {
        Instant now = clock.now();
        List<String> expired = new ArrayList<>();
        for (int i = 0; i < 1_001; i++) {
            String id = new ObjectId().toHexString();
            expired.add(id);
            redisTemplate.opsForZSet().add(RedisKey.CHAT_MESSAGE_ORDER.keyFor(roomId.toHexString()), id, i);
        }
        recordAccess(expired, now.minus(Duration.ofDays(8)));
        String recent = send("recent");

        cleanUpAt(now);

        assertThat(cachedMessageIds()).containsExactly(recent);
    }

    private void cleanUpAt(Instant now) {
        Clock cleanupClock = mock(Clock.class);
        given(cleanupClock.now()).willReturn(now);
        new ChatMessageScheduler(redisTemplate, cleanupClock, new ChatCacheProperties(Duration.ofDays(7), Duration.ofDays(7)), removeExpiredChatMessages_lua)
                .removeExpiringMessages();
    }

    private void recordAccess(List<String> ids, Instant accessedAt) {
        ids.forEach(id -> redisTemplate.opsForZSet().add(
                RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId.toHexString()), id, accessedAt.toEpochMilli()));
    }

    private List<String> cachedMessageIds() {
        return new ArrayList<>(redisTemplate.opsForZSet().range(RedisKey.CHAT_MESSAGE_ORDER.keyFor(roomId.toHexString()), 0, -1));
    }

    private List<String> scrollAll(int pageSize) {
        List<String> seen = new ArrayList<>();
        CursorPage<ChatMessage> page = page(null, pageSize);
        page.items().forEach(message -> seen.add(message.getId()));
        while (page.hasNext()) {
            page = page(page.items().get(page.items().size() - 1), pageSize);
            page.items().forEach(message -> seen.add(message.getId()));
        }
        return seen;
    }

    private ChatMessageCacheRefillEvent saveWithCacheFailure(ChatMessageSaveCommand command) {
        reset(outbox);
        willThrow(new RedisConnectionFailureException("redis down")).willAnswer(delegatesTo(messageCache))
                .given(commandCache).save(any());

        commands.save(command);

        ArgumentCaptor<AbstractOutboxEventList> published = ArgumentCaptor.forClass(AbstractOutboxEventList.class);
        then(outbox).should(times(2)).publish(published.capture());
        return (ChatMessageCacheRefillEvent) published.getAllValues().get(1).getEventList().get(0).getBody();
    }

    private void cacheRoomInfo() {
        redisTemplate.opsForHash().put(RedisKey.CHAT_ROOM_INFO.keyFor(roomId.toHexString()), "id", roomId.toHexString());
    }

    private String cachedMessageCount() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            byte[] count = connection.hashCommands().hGet(
                    RedisKey.CHAT_ROOM_INFO.keyFor(roomId.toHexString()).getBytes(StandardCharsets.UTF_8),
                    "msg_cnt".getBytes(StandardCharsets.UTF_8));
            return count == null ? null : new String(count, StandardCharsets.UTF_8);
        }
    }

    private ChatMessageSaveCommand command(String content) {
        return new ChatMessageSaveCommand(new ObjectId().toHexString(), roomId.toHexString(), WRITER_ID, content, null);
    }

    private CursorPage<ChatMessage> page(ChatMessage cursor) {
        return page(cursor, PAGE_SIZE);
    }

    /** 컨트롤러와 같은 방식으로 한 건 더 읽어 hasNext 를 정한다. */
    private CursorPage<ChatMessage> page(ChatMessage cursor, int pageSize) {
        ListChatMessagesQuery query = cursor == null
                ? ListChatMessagesQuery.firstPage(roomId.toHexString(), WRITER_ID, pageSize + 1)
                : ListChatMessagesQuery.prevPage(roomId.toHexString(), WRITER_ID, cursor.getId(), cursor.createdAtEpochMillis(), pageSize + 1);
        return CursorPages.from(queries.listMessages(query), pageSize, Function.identity());
    }

    private List<String> sendMany(int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(send(String.valueOf(i)));
        }
        return ids;
    }

    private String send(String content) {
        ChatMessageSaveCommand command = command(content);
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
