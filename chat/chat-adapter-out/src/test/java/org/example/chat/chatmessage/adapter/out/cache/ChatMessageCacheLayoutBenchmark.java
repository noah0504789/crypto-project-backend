package org.example.chat.chatmessage.adapter.out.cache;

import config.TestRedisConfig;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.common.redis.codec.RedisValueCodec;
import org.example.common.test.config.TestBootApplication;
import org.example.common.test.testcontainer.RedisTestContainerInitializer;
import org.example.common.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_BODY;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_DELETED;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_INFO;
import static org.example.common.enums.RedisKey.CHAT_MESSAGE_ORDER;
import static org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX;
import static org.example.common.enums.RedisKey.CHAT_ROOM_ACTIVITY_RECENT_INDEX;
import static org.example.common.enums.RedisKey.CHAT_ROOM_INFO;
import static org.example.common.enums.RedisKey.CHAT_ROOM_LAST_READ_SEQ;

/**
 * 메시지 캐시 구조 비교(이전: 본문 JSON 을 정렬 집합 멤버로 / 새: 순서 ZSET + 본문 Hash).
 * 같은 Redis 에서 저장·목록 조회·과거 페이지·오래된 메시지 삭제의 지연(p50·p95)과 메모리를 잰다.
 * 접근 기록 갱신은 두 구조가 같아 뺀다. CI 에서는 돌지 않는다: CHAT_BENCH=true 로 실행한다.
 */
@EnabledIfEnvironmentVariable(named = "CHAT_BENCH", matches = "true")
@DataRedisTest(properties = {"spring.data.redis.repositories.enabled=false"})
@ContextConfiguration(
        classes = {TestBootApplication.class, TestRedisConfig.class},
        initializers = RedisTestContainerInitializer.class
)
class ChatMessageCacheLayoutBenchmark {

    private static final int MESSAGES = 2_000;
    private static final int READS = 2_000;
    private static final int DELETES = 300;
    private static final int PAGE = 50;
    private static final String WRITER_ID = "writer-1";
    private static final String CONTENT = "벤치마크용 채팅 메시지 본문입니다. 평균적인 길이를 흉내 내려고 조금 길게 씁니다. 0123456789";

    private static final RedisScript<Boolean> LEGACY_STORE = RedisScript.of(new ClassPathResource("bench/legacy/storeChatMessage.lua"), Boolean.class);
    private static final RedisScript<List> LUA_LATEST = RedisScript.of(
            "local ids = redis.call('ZREVRANGE', KEYS[1], 0, tonumber(ARGV[1]) - 1) "
                    + "if #ids == 0 then return {} end "
                    + "return redis.call('HMGET', KEYS[2], unpack(ids))", List.class);
    private static final RedisScript<List> LUA_PAGE = RedisScript.of(
            "local ids = redis.call('ZREVRANGEBYSCORE', KEYS[1], ARGV[1], '-inf', 'LIMIT', 0, tonumber(ARGV[2])) "
                    + "if #ids == 0 then return {} end "
                    + "return redis.call('HMGET', KEYS[2], unpack(ids))", List.class);
    private static final RedisScript<Long> MEMORY_USAGE = RedisScript.of("return redis.call('MEMORY', 'USAGE', KEYS[1], 'SAMPLES', '0')", Long.class);
    private static final RedisScript<Long> LEGACY_DELETE = RedisScript.of(new ClassPathResource("bench/legacy/deleteChatMessage.lua"), Long.class);

    @Autowired
    private RedisTemplate<String, String> masterHashRedisTemplate;

    @Autowired
    private RedisChatMessageAdapter cache;

    @Autowired
    @Qualifier("redisChatMessageCodec")
    private RedisValueCodec<ChatMessage> codec;

    @MockitoBean
    private Clock clock;

    @Test
    @DisplayName("이전 구조와 새 구조의 지연·메모리 비교")
    void compareLayouts() {
        flush();
        String legacyRoom = "000000000000000000000001";
        String newRoom = "000000000000000000000002";
        List<ChatMessage> legacyMessages = messages(legacyRoom, 1);
        List<ChatMessage> newMessages = messages(newRoom, 2);

        // 두 구조를 같은 조건에 두려고 예열을 먼저 하고, 매 반복마다 번갈아(순서도 바꿔 가며) 잰다.
        warmUp();

        long[][] store = measurePair(MESSAGES,
                i -> legacyStore(legacyMessages.get(i)),
                i -> cache.save(newMessages.get(i)));

        long legacyMemory = memory(CHAT_MESSAGE_INFO.keyFor(legacyRoom));
        long newMemory = memory(CHAT_MESSAGE_ORDER.keyFor(newRoom)) + memory(CHAT_MESSAGE_BODY.keyFor(newRoom));

        long[][] latest = measurePair(READS, i -> legacyLatest(legacyRoom), i -> newLatest(newRoom));
        long[][] page = measurePair(READS,
                i -> legacyPage(legacyRoom, legacyMessages.get(MESSAGES / 2)),
                i -> newPage(newRoom, newMessages.get(MESSAGES / 2)));

        long[][] latestLua = measurePair(READS, i -> legacyLatest(legacyRoom), i -> luaLatest(newRoom));
        long[][] pageLua = measurePair(READS,
                i -> legacyPage(legacyRoom, legacyMessages.get(MESSAGES / 2)),
                i -> luaPage(newRoom, newMessages.get(MESSAGES / 2)));

        // 최신 200건 밖(가장 오래된 쪽)부터 지운다. 이전 구조는 생성 시각을 알 때의 점수 조회 경로를 쓴다.
        long[][] delete = measurePair(DELETES,
                i -> legacyDelete(legacyMessages.get(i)),
                i -> cache.hardDelete(newMessages.get(i).getId(), newRoom, 0L));

        long[] legacyStore = store[0];
        long[] newStore = store[1];
        long[] legacyLatest = latest[0];
        long[] newLatest = latest[1];
        long[] legacyPage = page[0];
        long[] newPage = page[1];
        long[] legacyDelete = delete[0];
        long[] newDelete = delete[1];

        StringBuilder report = new StringBuilder()
                .append("\n| 항목 | 이전 p50(µs) | 이전 p95(µs) | 새 p50(µs) | 새 p95(µs) | p95 변화 |\n|---|---|---|---|---|---|\n");
        row(report, "저장", legacyStore, newStore);
        row(report, "최신 50건 조회", legacyLatest, newLatest);
        row(report, "과거 50건 페이지", legacyPage, newPage);
        row(report, "최신 50건 조회(Lua 1왕복)", latestLua[0], latestLua[1]);
        row(report, "과거 50건 페이지(Lua 1왕복)", pageLua[0], pageLua[1]);
        row(report, "200건 밖 삭제", legacyDelete, newDelete);
        report.append(String.format("%n메모리(%d건): 이전 %,d B / 새 %,d B (%+.1f%%)%n",
                MESSAGES, legacyMemory, newMemory, (newMemory - legacyMemory) * 100.0 / legacyMemory));
        System.out.println("[CHAT_BENCH]" + report);
    }

    private void legacyStore(ChatMessage message) {
        String roomId = message.getRoomId();
        masterHashRedisTemplate.execute(LEGACY_STORE, List.of(
                CHAT_MESSAGE_INFO.keyFor(roomId),
                CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
                CHAT_ROOM_INFO.keyFor(roomId),
                CHAT_ROOM_LAST_READ_SEQ.keyFor(roomId),
                CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(),
                CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(message.getWriterId()),
                CHAT_MESSAGE_DELETED.keyFor(message.getId())
        ), message.getId(), roomId, message.createdAtInstant().toString(), String.valueOf(message.createdAtEpochMillis()),
                message.getContent(), message.getWriterId(), codec.write(message));
    }

    private void legacyDelete(ChatMessage message) {
        String roomId = message.getRoomId();
        masterHashRedisTemplate.execute(LEGACY_DELETE, List.of(
                CHAT_MESSAGE_INFO.keyFor(roomId),
                CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(roomId),
                CHAT_ROOM_INFO.keyFor(roomId),
                CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(),
                CHAT_MESSAGE_DELETED.keyFor(message.getId())
        ), message.getId(), roomId, "0", "600", String.valueOf(message.createdAtEpochMillis()));
    }

    private void legacyLatest(String roomId) {
        Set<String> values = masterHashRedisTemplate.opsForZSet().reverseRange(CHAT_MESSAGE_INFO.keyFor(roomId), 0, PAGE - 1);
        values.forEach(codec::read);
    }

    private void newLatest(String roomId) {
        Set<String> ids = masterHashRedisTemplate.opsForZSet().reverseRange(CHAT_MESSAGE_ORDER.keyFor(roomId), 0, PAGE - 1);
        List<Object> bodies = masterHashRedisTemplate.opsForHash().multiGet(CHAT_MESSAGE_BODY.keyFor(roomId), new ArrayList<>(ids));
        bodies.forEach(body -> codec.read((String) body));
    }

    private void legacyPage(String roomId, ChatMessage cursor) {
        Set<String> values = masterHashRedisTemplate.opsForZSet().reverseRangeByScore(
                CHAT_MESSAGE_INFO.keyFor(roomId), Double.NEGATIVE_INFINITY, Math.nextDown((double) cursor.createdAtEpochMillis()), 0, PAGE * 2L);
        values.stream().limit(PAGE).forEach(codec::read);
    }

    private void newPage(String roomId, ChatMessage cursor) {
        Set<String> ids = masterHashRedisTemplate.opsForZSet().reverseRangeByScore(
                CHAT_MESSAGE_ORDER.keyFor(roomId), Double.NEGATIVE_INFINITY, cursor.createdAtEpochMillis(), 0, PAGE * 2L);
        List<Object> pageIds = new ArrayList<>(ids.stream().limit(PAGE).toList());
        List<Object> bodies = masterHashRedisTemplate.opsForHash().multiGet(CHAT_MESSAGE_BODY.keyFor(roomId), pageIds);
        bodies.forEach(body -> codec.read((String) body));
    }

    @SuppressWarnings("unchecked")
    private void luaLatest(String roomId) {
        List<Object> bodies = masterHashRedisTemplate.execute(LUA_LATEST,
                List.of(CHAT_MESSAGE_ORDER.keyFor(roomId), CHAT_MESSAGE_BODY.keyFor(roomId)), String.valueOf(PAGE));
        bodies.forEach(body -> codec.read((String) body));
    }

    @SuppressWarnings("unchecked")
    private void luaPage(String roomId, ChatMessage cursor) {
        List<Object> bodies = masterHashRedisTemplate.execute(LUA_PAGE,
                List.of(CHAT_MESSAGE_ORDER.keyFor(roomId), CHAT_MESSAGE_BODY.keyFor(roomId)),
                String.valueOf(cursor.createdAtEpochMillis()), String.valueOf(PAGE));
        bodies.forEach(body -> codec.read((String) body));
    }

    private List<ChatMessage> messages(String roomId, int prefix) {
        List<ChatMessage> messages = new ArrayList<>();
        LocalDateTime base = LocalDateTime.of(2026, 1, 1, 0, 0);
        for (int i = 0; i < MESSAGES; i++) {
            messages.add(ChatMessage.create(String.format("%d%023x", prefix, i), roomId, WRITER_ID, CONTENT, base.plusSeconds(i)));
        }
        return messages;
    }

    private void warmUp() {
        String legacyRoom = "0000000000000000000000ff";
        String newRoom = "0000000000000000000000fe";
        List<ChatMessage> legacyMessages = messages(legacyRoom, 3);
        List<ChatMessage> newMessages = messages(newRoom, 4);
        for (int i = 0; i < MESSAGES; i++) {
            legacyStore(legacyMessages.get(i));
            cache.save(newMessages.get(i));
            legacyLatest(legacyRoom);
            newLatest(newRoom);
            legacyPage(legacyRoom, legacyMessages.get(i));
            newPage(newRoom, newMessages.get(i));
        }
        for (int i = 0; i < DELETES; i++) {
            legacyDelete(legacyMessages.get(i));
            cache.hardDelete(newMessages.get(i).getId(), newRoom, 0L);
        }
    }

    private static long[][] measurePair(int count, IntConsumer legacy, IntConsumer fresh) {
        long[] legacyNanos = new long[count];
        long[] freshNanos = new long[count];
        for (int i = 0; i < count; i++) {
            if (i % 2 == 0) {
                legacyNanos[i] = time(legacy, i);
                freshNanos[i] = time(fresh, i);
            } else {
                freshNanos[i] = time(fresh, i);
                legacyNanos[i] = time(legacy, i);
            }
        }
        Arrays.sort(legacyNanos);
        Arrays.sort(freshNanos);
        return new long[][]{legacyNanos, freshNanos};
    }

    private static long time(IntConsumer action, int i) {
        long start = System.nanoTime();
        action.accept(i);
        return System.nanoTime() - start;
    }

    private static void row(StringBuilder report, String name, long[] legacy, long[] fresh) {
        long legacyP95 = percentile(legacy, 95);
        long newP95 = percentile(fresh, 95);
        report.append(String.format("| %s | %,d | %,d | %,d | %,d | %+.1f%% |%n", name,
                percentile(legacy, 50) / 1_000, legacyP95 / 1_000, percentile(fresh, 50) / 1_000, newP95 / 1_000,
                (newP95 - legacyP95) * 100.0 / legacyP95));
    }

    private static long percentile(long[] sorted, int p) {
        return sorted[Math.min(sorted.length - 1, (int) Math.ceil(sorted.length * p / 100.0) - 1)];
    }

    private long memory(String key) {
        Long bytes = masterHashRedisTemplate.execute(MEMORY_USAGE, List.of(key));
        return bytes == null ? 0 : bytes;
    }

    private void flush() {
        try (RedisConnection connection = masterHashRedisTemplate.getRequiredConnectionFactory().getConnection()) {
            connection.serverCommands().flushAll();
        }
    }
}
