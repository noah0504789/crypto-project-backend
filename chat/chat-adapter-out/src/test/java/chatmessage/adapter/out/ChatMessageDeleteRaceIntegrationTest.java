package chatmessage.adapter.out;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.RepeatedTest;
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessage;
import org.example.chat.chatmessage.application.service.result.ChatMessageDeleteOutcome;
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

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 보상 삭제(hardDelete)와 늦은 저장(저장 소비)이 같은 메시지 ID 에서 어떤 순서로 만나도 본문이 남지 않고
 * 방 메시지 수·최근 메시지·캐시가 맞는지 실제 MongoDB·Redis 로 확인한다.
 * Kafka·폴러는 띄우지 않고 저장 요청의 커밋 후 캐시 반영과 저장 소비를 직접 호출한다.
 */
@DataMongoTest
@ImportAutoConfiguration(RedisAutoConfiguration.class)
@ContextConfiguration(
        classes = {TestBootApplication.class, TestMongoConfig.class, TestRedisConfig.class},
        initializers = {MongoDBTestContainerInitializer.class, RedisTestContainerInitializer.class}
)
class ChatMessageDeleteRaceIntegrationTest {

    private static final String WRITER_ID = "writer-1";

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

    private final ObjectId roomId = new ObjectId();

    @BeforeEach
    void setUp() {
        mongoTemplate.getDb().drop();
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            connection.serverCommands().flushAll();
        }

        MongoChatMessageAdapter messages = new MongoChatMessageAdapter(messageRepository, clock);
        commands = new ChatMessageCommandService(messages, messageCache, roomAdapter, mock(OutboxEventListPublishPort.class), clock,
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
        events = new ChatMessageEventService(messages, roomAdapter, mock(DlqEventListPublishPort.class), runningMetrics());

        roomRepository.save(MongoChatRoom.fromDomain(ChatRoom.create(
                roomId.toHexString(), WRITER_ID, "경합방", "설명", ChatRoomCategory.values()[0], LocalDateTime.of(2026, 1, 1, 12, 0))));
    }

    @Test
    @DisplayName("삭제 → 늦은 저장: 삭제 표식이 뒤늦은 저장을 막아 본문·방 집계·캐시에 남지 않는다(재현했던 경합)")
    void deleteThenLatePersist() {
        ChatMessage message = message("안녕", 1);

        messageCache.save(message);
        ChatMessageDeleteOutcome outcome = commands.hardDelete(message.getId(), message.getRoomId());
        persist(message);

        assertThat(outcome).isEqualTo(ChatMessageDeleteOutcome.NOT_FOUND);
        assertCancelled(message, 0L);
    }

    @Test
    @DisplayName("같은 방의 A 는 전송 실패, B 는 저장 대기 중: A 만 취소되고 B 는 늦은 저장 전후 모두 보이며, A 는 늦은 저장·캐시 복구·중복 삭제 뒤에도 보이지 않는다")
    void cancelOneWhileAnotherPending() {
        ChatMessage a = message("A", 1);
        ChatMessage b = message("B", 2);
        messageCache.save(a);
        messageCache.save(b);

        commands.hardDelete(a.getId(), a.getRoomId());
        assertThat(messageCache.listLatestMessages(roomId.toHexString(), 10)).extracting(ChatMessage::getId).containsExactly(b.getId());

        persist(a);
        persist(b);
        messageCache.warmUpList(List.of(a, b), roomId.toHexString());
        commands.hardDelete(a.getId(), a.getRoomId());

        assertThat(messageCache.listLatestMessages(roomId.toHexString(), 10)).extracting(ChatMessage::getId).containsExactly(b.getId());
        assertCancelled(a, 1L);
        assertThat(messageRepository.findById(new ObjectId(b.getId())).orElseThrow().getContent()).isEqualTo("B");
    }

    @Test
    @DisplayName("삭제 뒤에 늦게 도는 저장 요청의 커밋 후 캐시 반영도 메시지를 되살리지 못한다")
    void deleteThenLateCacheSave() {
        ChatMessage message = message("안녕", 1);

        commands.hardDelete(message.getId(), message.getRoomId());
        messageCache.save(message);
        persist(message);

        assertCancelled(message, 0L);
    }

    @Test
    @DisplayName("저장 → 삭제: 본문을 지우고 방 메시지 수를 한 번 줄이며, 최근 메시지는 남은 메시지로 바뀐다")
    void persistThenDelete() {
        ChatMessage kept = message("남는다", 1);
        ChatMessage cancelled = message("지운다", 2);
        saveAndPersist(kept);
        saveAndPersist(cancelled);

        ChatMessageDeleteOutcome outcome = commands.hardDelete(cancelled.getId(), cancelled.getRoomId());

        assertThat(outcome).isEqualTo(ChatMessageDeleteOutcome.DELETED);
        assertCancelled(cancelled, 1L);
        assertThat(messageIdsOf(messageRepository.listLatestMessages(roomId, 10))).isEqualTo(List.of(kept.getId()));
    }

    @Test
    @DisplayName("삭제 → 삭제(응답 유실 후 재시도): 메시지 수를 두 번 줄이지 않는다")
    void deleteTwice() {
        ChatMessage message = message("안녕", 1);
        saveAndPersist(message);

        ChatMessageDeleteOutcome first = commands.hardDelete(message.getId(), message.getRoomId());
        ChatMessageDeleteOutcome second = commands.hardDelete(message.getId(), message.getRoomId());

        assertThat(first).isEqualTo(ChatMessageDeleteOutcome.DELETED);
        assertThat(second).isEqualTo(ChatMessageDeleteOutcome.ALREADY_DELETED);
        assertCancelled(message, 0L);
    }

    @Test
    @DisplayName("삭제 → 저장 → 재전송(Kafka 재전달·DLQ 재처리): 몇 번 와도 저장되지 않는다")
    void deleteThenPersistRedelivered() {
        ChatMessage message = message("안녕", 1);

        commands.hardDelete(message.getId(), message.getRoomId());
        persist(message);
        persist(message);
        events.handle(new ChatMessagePersistEvent(ChatMessagePayloadMapper.fromDomain(message)), "tx-single");

        assertCancelled(message, 0L);
    }

    @RepeatedTest(10)
    @DisplayName("저장과 삭제가 동시에 와도 결국 본문이 남지 않고 방 메시지 수는 0 이다")
    void concurrentPersistAndDelete() throws Exception {
        ChatMessage message = message("동시", 1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<?> persisting = executor.submit(() -> {
                start.await();
                persist(message);
                return null;
            });
            Future<?> deleting = executor.submit(() -> {
                start.await();
                commands.hardDelete(message.getId(), message.getRoomId());
                return null;
            });
            start.countDown();
            persisting.get(10, TimeUnit.SECONDS);
            deleting.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertCancelled(message, 0L);
    }

    @Test
    @DisplayName("정상·중복·취소 메시지가 섞인 배치는 신규 메시지만 한 번 집계한다")
    void mixedBatchCountsOnlyNewMessages() {
        ChatMessage existing = message("기존", 1);
        ChatMessage cancelled = message("취소", 2);
        ChatMessage fresh = message("신규", 3);
        saveAndPersist(existing);
        commands.hardDelete(cancelled.getId(), cancelled.getRoomId());

        events.handleBatch(List.of(persistEvent(existing), persistEvent(cancelled), persistEvent(fresh)), "tx-batch");

        assertThat(roomRepository.findById(roomId).orElseThrow().getMsgCnt()).isEqualTo(2L);
        assertThat(messageRepository.findById(new ObjectId(cancelled.getId())).orElseThrow().isDeleted()).isTrue();
        assertThat(messageRepository.findById(new ObjectId(fresh.getId())).orElseThrow().getContent()).isEqualTo("신규");
    }

    private static List<String> messageIdsOf(List<MongoChatMessage> documents) {
        return documents.stream().map(document -> document.getId().toHexString()).toList();
    }

    private ChatMessage message(String content, int minute) {
        return ChatMessage.create(new ObjectId().toHexString(), roomId.toHexString(), WRITER_ID, content, LocalDateTime.of(2026, 1, 1, 12, minute));
    }

    private void saveAndPersist(ChatMessage message) {
        messageCache.save(message);
        persist(message);
    }

    private void persist(ChatMessage message) {
        events.handleBatch(List.of(persistEvent(message)), "tx-" + message.getId());
    }

    private ChatMessagePersistEvent persistEvent(ChatMessage message) {
        return new ChatMessagePersistEvent(ChatMessagePayloadMapper.fromDomain(message));
    }

    private void assertCancelled(ChatMessage message, long expectedMsgCnt) {
        MongoChatMessage document = messageRepository.findById(new ObjectId(message.getId())).orElseThrow();
        assertThat(document.isDeleted()).isTrue();
        assertThat(document.getContent()).isNull();
        assertThat(roomRepository.findById(roomId).orElseThrow().getMsgCnt()).isEqualTo(expectedMsgCnt);
        assertThat(messageCache.listLatestMessages(message.getRoomId(), 10)).extracting(ChatMessage::getId).doesNotContain(message.getId());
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
