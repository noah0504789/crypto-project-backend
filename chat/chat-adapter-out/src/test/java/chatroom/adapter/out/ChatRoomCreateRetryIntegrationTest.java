package chatroom.adapter.out;

import java.util.List;
import java.util.Optional;
import org.example.chat.chatroom.application.service.result.ChatRoomLeaveResult;
import org.example.chat.chatroom.application.port.in.PopularChatRoomRefreshUseCase;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import config.TestMongoConfig;
import org.bson.types.ObjectId;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoom;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomAdapter;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomRepository;
import org.example.chat.chatroom.application.exception.DuplicateChatRoomTitleException;
import org.example.chat.chatroom.application.port.in.ChatRoomCommandUseCase;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.application.service.ChatRoomCommandService;
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.MongoDBTestContainerInitializer;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** 재시도 advice 가 트랜잭션 advice 바깥에서 도는지 실제 프록시와 Mongo 로 확인한다. 어댑터 테스트로는 재시도가 걸리지 않는다. */
@DataMongoTest
@ContextConfiguration(
        classes = {TestBootApplication.class, TestMongoConfig.class, ChatRoomCreateRetryIntegrationTest.ServiceConfig.class},
        initializers = MongoDBTestContainerInitializer.class
)
@TestPropertySource(properties = {
        "chat.retry.max-attempts=3",
        "chat.retry.backoff-delay-ms=100",
        "chat.retry.backoff-multiplier=2"
})
class ChatRoomCreateRetryIntegrationTest {

    private static final String TITLE = "같은 제목";

    @Autowired
    private ChatRoomCommandUseCase commands;

    @Autowired
    private BlockingFirstCreate persistence;

    @Autowired
    private MongoChatRoomRepository chatRoomRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void setUp() {
        mongoTemplate.getDb().drop();
        mongoTemplate.indexOps(MongoChatRoom.class).ensureIndex(new Index()
                .on("title", Sort.Direction.ASC)
                .unique()
                .named("title")
                .partial(PartialIndexFilter.of(Criteria.where("deleted").is(false))));
        persistence.reset();
    }

    @Test
    @DisplayName("트랜잭션 안에서 같은 제목 생성이 겹치면 두 번째 요청은 트랜잭션 바깥 재시도 끝에 제목 충돌(409)로 끝난다")
    void overlappingCreateEndsAsConflictAfterRetry() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = executor.submit(() -> commands.create(command("host-1")));
            assertThat(persistence.firstWrote.await(10, TimeUnit.SECONDS)).isTrue();

            Future<Throwable> second = executor.submit(() -> catchThrowable(() -> commands.create(command("host-2"))));

            first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isInstanceOf(DuplicateChatRoomTitleException.class);
        } finally {
            executor.shutdownNow();
        }

        assertThat(persistence.calls.get()).as("첫 생성 1번 + 두 번째 요청의 첫 시도·재시도").isGreaterThanOrEqualTo(3);
        assertThat(chatRoomRepository.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("겹치지 않으면 같은 제목 두 번째 생성은 재시도 없이 바로 제목 충돌로 끝난다")
    void sequentialDuplicateIsConflictWithoutRetry() {
        persistence.blockFirst = false;
        commands.create(command("host-1"));

        assertThatThrownBy(() -> commands.create(command("host-2")))
                .isInstanceOf(DuplicateChatRoomTitleException.class);
        assertThat(persistence.calls.get()).isEqualTo(2);
    }

    private static ChatRoomCreateCommand command(String hostId) {
        return new ChatRoomCreateCommand(hostId, TITLE, "description", ChatRoomCategory.values()[0]);
    }

    /** 첫 생성이 쓰기를 마친 뒤 커밋하지 않고, 두 번째 요청의 첫 시도가 충돌할 때까지 트랜잭션을 붙잡아 둔다. */
    static class BlockingFirstCreate implements ChatRoomPersistencePort {

        private final MongoChatRoomAdapter delegate;
        private final AtomicInteger calls = new AtomicInteger();
        private volatile boolean blockFirst = true;
        private volatile CountDownLatch firstWrote = new CountDownLatch(1);
        private volatile CountDownLatch secondTried = new CountDownLatch(1);

        BlockingFirstCreate(MongoChatRoomAdapter delegate) {
            this.delegate = delegate;
        }

        void reset() {
            calls.set(0);
            blockFirst = true;
            firstWrote = new CountDownLatch(1);
            secondTried = new CountDownLatch(1);
        }

        @Override
        public ChatRoom create(ChatRoom chatRoom) {
            int call = calls.incrementAndGet();
            if (!blockFirst) {
                return delegate.create(chatRoom);
            }
            if (call == 1) {
                ChatRoom created = delegate.create(chatRoom);
                firstWrote.countDown();
                await(secondTried);
                return created;
            }
            try {
                return delegate.create(chatRoom);
            } finally {
                secondTried.countDown();
            }
        }

        private static void await(CountDownLatch latch) {
            try {
                if (!latch.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("두 번째 요청의 첫 시도를 기다리다 시간이 지났다");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }

        @Override public java.util.Optional<ChatRoom> findById(String id) { return delegate.findById(id); }
        @Override public java.util.Optional<ChatRoom> findByIdWithLatestMessage(String id) { return delegate.findByIdWithLatestMessage(id); }
        @Override public java.util.List<ChatRoom> listByIdsWithLatestMessage(java.util.List<String> ids) { return delegate.listByIdsWithLatestMessage(ids); }
        @Override public java.util.List<ChatRoom> listPopularRooms(ChatRoomCategory category, int limit) { return delegate.listPopularRooms(category, limit); }
        @Override public java.util.List<ChatRoom> listPopularRoomsAfter(ChatRoomCategory category, String lastRoomId, Long lastPopularity, int limit) { return delegate.listPopularRoomsAfter(category, lastRoomId, lastPopularity, limit); }
        @Override public java.util.List<ChatRoom> listRoomsForPopularityRecompute(ChatRoomCategory category) { return delegate.listRoomsForPopularityRecompute(category); }
        @Override public void updatePopularities(java.util.Map<String, Long> roomIdToPopularity) { delegate.updatePopularities(roomIdToPopularity); }
        @Override public java.util.List<org.example.chat.chatroom.application.service.result.MyChatRoomState> listMyRoomStates(String memberId) { return delegate.listMyRoomStates(memberId); }
        @Override public Long getLastReadSeq(String id, String memberId) { return delegate.getLastReadSeq(id, memberId); }
        @Override public java.util.List<org.example.chat.chatroom.application.service.result.ChatRoomMemberReadState> listMemberReadStates(String id) { return delegate.listMemberReadStates(id); }
        @Override public boolean existsByTitle(String title) { return delegate.existsByTitle(title); }
        @Override public ChatRoom updateRoomAndReturn(String id, java.util.Map<String, Object> updates) { return delegate.updateRoomAndReturn(id, updates); }
        @Override public long updateMessageState(String id, int count, long lastMessageCreatedAtMs) { return delegate.updateMessageState(id, count, lastMessageCreatedAtMs); }
        @Override public void decrementMessageCount(String id) { delegate.decrementMessageCount(id); }
        @Override public void activateMembership(String id, String memberId, Long lastMsgReadSeq) { delegate.activateMembership(id, memberId, lastMsgReadSeq); }
        @Override public boolean joinMembership(String id, String memberId) { return delegate.joinMembership(id, memberId); }
        @Override public void deleteMembership(String id, String memberId) { delegate.deleteMembership(id, memberId); }
        @Override public Optional<ChatRoomLeaveResult> leave(String id, String memberId) { return delegate.leave(id, memberId); }
        @Override public boolean close(String id) { return delegate.close(id); }
        @Override public List<String> findRoomIdsPendingCleanup(int limit) { return delegate.findRoomIdsPendingCleanup(limit); }
        @Override public void cleanupClosedRoom(String id) { delegate.cleanupClosedRoom(id); }
    }

    @TestConfiguration
    @EnableRetry
    @EnableTransactionManagement
    static class ServiceConfig {

        @Bean("chatMongoTransactionManager")
        MongoTransactionManager chatMongoTransactionManager(MongoDatabaseFactory mongoDatabaseFactory) {
            return new MongoTransactionManager(mongoDatabaseFactory);
        }

        @Bean
        BlockingFirstCreate blockingFirstCreate(MongoChatRoomAdapter adapter) {
            return new BlockingFirstCreate(adapter);
        }

        @Bean
        ChatRoomCommandService chatRoomCommandService(BlockingFirstCreate persistence) {
            ChatRoomIdGeneratorPort idGenerator = mock(ChatRoomIdGeneratorPort.class);
            given(idGenerator.generate()).willAnswer(invocation -> new ObjectId().toHexString());
            Clock clock = mock(Clock.class);
            given(clock.nowLocalDateTime()).willReturn(LocalDateTime.of(2026, 1, 1, 12, 0));
            return new ChatRoomCommandService(
                    mock(ChatRoomCachePort.class),
                    persistence,
                    idGenerator,
                    mock(OutboxEventListPublishPort.class),
                    clock,
                    new TransactionTemplate(mock(PlatformTransactionManager.class)),
                mock(PopularChatRoomRefreshUseCase.class)
            );
        }
    }
}
