package chatroom.adapter.out;

import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException;
import org.example.chat.chatroom.application.port.in.PopularChatRoomRefreshUseCase;
import org.springframework.transaction.PlatformTransactionManager;
import config.TestMongoConfig;
import org.bson.types.ObjectId;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoom;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomAdapter;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomMembership;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomMembershipRepository;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomRepository;
import org.example.chat.chatroom.application.exception.DuplicateChatRoomTitleException;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomIdGeneratorPort;
import org.example.chat.chatroom.application.service.ChatRoomCommandService;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.example.chat.infra.exception.MongoChatPersistenceExceptionTranslator;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.MongoDBTestContainerInitializer;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.BDDMockito.then;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;

@DataMongoTest
@ContextConfiguration(
        classes = {TestBootApplication.class, TestMongoConfig.class},
        initializers = MongoDBTestContainerInitializer.class
)
class ChatRoomConcurrentWriteIntegrationTest {

    private static final String HOST_ID = "host-1";
    private static final ChatRoomCategory CATEGORY = ChatRoomCategory.values()[0];

    @Autowired
    private MongoChatRoomAdapter adapter;

    @Autowired
    private MongoChatRoomRepository chatRoomRepository;

    @Autowired
    private MongoChatRoomMembershipRepository membershipRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private MongoDatabaseFactory mongoDatabaseFactory;

    private ChatRoomCachePort cache;
    private ChatRoomCommandService commands;

    private final ObjectId roomId = new ObjectId();

    @BeforeEach
    void setUp() {
        mongoTemplate.getDb().drop();
        mongoTemplate.indexOps(MongoChatRoom.class).ensureIndex(new Index()
                .on("title", Sort.Direction.ASC)
                .unique()
                .named("title")
                .partial(PartialIndexFilter.of(Criteria.where("deleted").is(false))));
        mongoTemplate.createCollection(MongoChatRoomMembership.class);

        cache = mock(ChatRoomCachePort.class);
        commands = new ChatRoomCommandService(
                cache, adapter, mock(ChatRoomIdGeneratorPort.class), mock(OutboxEventListPublishPort.class), mock(Clock.class),
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                mock(PopularChatRoomRefreshUseCase.class)
        );

        chatRoomRepository.save(MongoChatRoom.fromDomain(room(roomId, "동시 쓰기방")));
    }

    @ParameterizedTest(name = "{0}명")
    @ValueSource(ints = {10, 50})
    @DisplayName("같은 방에 동시에 참여해도 모두 성공하고 모두 멤버로 남는다")
    void concurrentJoinsAllSucceed(int joiners) throws Exception {
        List<String> memberIds = IntStream.range(0, joiners).mapToObj(i -> "joiner-" + i).toList();

        List<Boolean> results = runConcurrently(memberIds.stream()
                .map(memberId -> (Callable<Boolean>) () -> commands.join(roomId.toHexString(), memberId))
                .toList());

        assertThat(results).hasSize(joiners).containsOnly(true);
        assertThat(adapter.findById(roomId.toHexString()).orElseThrow().getMemberIds())
                .containsExactlyInAnyOrderElementsOf(concat(List.of(HOST_ID), memberIds));
    }

    @Test
    @DisplayName("같은 방에서 참여와 퇴장이 동시에 섞여도 참여자만 남고 퇴장자의 멤버십 문서는 지워진다")
    void concurrentJoinsAndLeavesConverge() throws Exception {
        List<String> leavers = IntStream.range(0, 10).mapToObj(i -> "leaver-" + i).toList();
        List<String> joiners = IntStream.range(0, 10).mapToObj(i -> "joiner-" + i).toList();
        leavers.forEach(memberId -> {
            adapter.joinMembership(roomId.toHexString(), memberId);
            adapter.activateMembership(roomId.toHexString(), memberId, 1L);
        });

        List<Callable<Object>> tasks = new ArrayList<>();
        joiners.forEach(memberId -> tasks.add(() -> commands.join(roomId.toHexString(), memberId)));
        leavers.forEach(memberId -> tasks.add(() -> {
            commands.leave(roomId.toHexString(), memberId);
            return null;
        }));
        runConcurrently(tasks);

        assertThat(adapter.findById(roomId.toHexString()).orElseThrow().getMemberIds())
                .containsExactlyInAnyOrderElementsOf(concat(List.of(HOST_ID), joiners));
        assertThat(leavers).allSatisfy(memberId -> assertThat(
                membershipRepository.findById(MongoChatRoomMembership.generateId(roomId.toHexString(), memberId))
        ).isEmpty());
    }

    @Test
    @DisplayName("마지막 두 명이 동시에 퇴장해도 방은 한 번만 닫히고 방 전체 캐시도 한 번만 지운다")
    void lastTwoConcurrentLeavesCloseRoomOnce() throws Exception {
        String member = "member-1";
        adapter.joinMembership(roomId.toHexString(), member);

        runConcurrently(List.of(
                () -> {
                    commands.leave(roomId.toHexString(), HOST_ID);
                    return null;
                },
                () -> {
                    commands.leave(roomId.toHexString(), member);
                    return null;
                }
        ));

        MongoChatRoom closed = chatRoomRepository.findById(roomId).orElseThrow();
        assertThat(closed.getMemberIds()).isEmpty();
        assertThat(closed.isDeleted()).isTrue();
        assertThat(closed.getCleanupPending()).isTrue();
        then(cache).should(times(1)).deleteRoom(eq(roomId.toHexString()), any(), any(), any());
    }

    @ParameterizedTest(name = "{index}회차")
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10})
    @DisplayName("마지막 퇴장과 참여가 겹치면 먼저 반영된 쪽이 이긴다 — 참여가 먼저면 방이 남고, 폐쇄가 먼저면 참여가 거절된다")
    void lastLeaveAndJoinRace(int round) throws Exception {
        ObjectId raceRoomId = new ObjectId();
        chatRoomRepository.save(MongoChatRoom.fromDomain(room(raceRoomId, "경합방-" + round)));
        String newcomer = "newcomer-" + round;

        List<String> results = runConcurrently(List.of(
                () -> {
                    commands.leave(raceRoomId.toHexString(), HOST_ID);
                    return "left";
                },
                () -> {
                    try {
                        commands.join(raceRoomId.toHexString(), newcomer);
                        return "joined";
                    } catch (ChatRoomNotFoundException e) {
                        return "rejected";
                    }
                }
        ));

        MongoChatRoom after = chatRoomRepository.findById(raceRoomId).orElseThrow();
        if (results.contains("rejected")) {
            assertThat(after.isDeleted()).isTrue();
            assertThat(after.getMemberIds()).isEmpty();
        } else {
            assertThat(after.isDeleted()).isFalse();
            assertThat(after.getMemberIds()).containsExactly(newcomer);
        }
    }

    @Test
    @DisplayName("퇴장 뒤 재참여한 멤버의 새 읽음 상태는 중복 퇴장이나 열린 방의 정리 주기에 지워지지 않는다")
    void rejoinedMembershipSurvivesDuplicateLeaveAndCleanup() {
        String member = "member-1";
        adapter.joinMembership(roomId.toHexString(), member);
        commands.leave(roomId.toHexString(), member);
        commands.leave(roomId.toHexString(), member);

        adapter.joinMembership(roomId.toHexString(), member);
        adapter.activateMembership(roomId.toHexString(), member, 7L);
        adapter.findRoomIdsPendingCleanup(10).forEach(adapter::cleanupClosedRoom);

        assertThat(adapter.getLastReadSeq(roomId.toHexString(), member)).isEqualTo(7L);
        assertThat(chatRoomRepository.findById(roomId).orElseThrow().getMemberIds()).contains(member);
    }

    @Test
    @DisplayName("트랜잭션 안의 쓰기 충돌(WriteConflict)은 TransientTransactionError 라 일시 장애로 분류된다")
    void writeConflictInTransactionIsTemporary() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(new MongoTransactionManager(mongoDatabaseFactory));
        CountDownLatch firstWrote = new CountDownLatch(1);
        CountDownLatch secondTried = new CountDownLatch(1);
        AtomicReference<RuntimeException> conflict = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = executor.submit(() -> transaction.executeWithoutResult(status -> {
                chatRoomRepository.addMemberToOpenRoom(roomId, "member-a");
                firstWrote.countDown();
                await(secondTried);
            }));
            Future<?> second = executor.submit(() -> {
                await(firstWrote);
                try {
                    transaction.executeWithoutResult(status -> chatRoomRepository.addMemberToOpenRoom(roomId, "member-b"));
                } catch (RuntimeException e) {
                    conflict.set(e);
                } finally {
                    secondTried.countDown();
                }
            });
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(conflict.get()).isNotNull();
        assertThat(MongoChatPersistenceExceptionTranslator.translate("join", conflict.get()))
                .isInstanceOf(TemporaryChatPersistenceException.class);
    }

    @Test
    @DisplayName("요청 검증을 통과한 동시 요청이 같은 제목으로 생성·수정하면 제목 충돌 예외가 난다")
    void duplicateTitleIsConflict() {
        adapter.create(room(new ObjectId(), "같은 제목"));
        ObjectId otherRoomId = new ObjectId();

        assertThatThrownBy(() -> adapter.create(room(otherRoomId, "같은 제목")))
                .isInstanceOf(DuplicateChatRoomTitleException.class);
        assertThatThrownBy(() -> adapter.updateRoomAndReturn(roomId.toHexString(), Map.of("title", "같은 제목")))
                .isInstanceOf(DuplicateChatRoomTitleException.class);
    }

    private <T> List<T> runConcurrently(List<? extends Callable<T>> tasks) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> futures = tasks.stream()
                    .map(task -> executor.submit(() -> {
                        start.await();
                        return task.call();
                    }))
                    .toList();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("상대 트랜잭션을 기다리다 시간이 지났다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static ChatRoom room(ObjectId id, String title) {
        return ChatRoom.create(id.toHexString(), HOST_ID, title, "description", CATEGORY, LocalDateTime.of(2026, 1, 1, 12, 0));
    }

    private static List<String> concat(List<String> first, List<String> second) {
        List<String> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }
}
