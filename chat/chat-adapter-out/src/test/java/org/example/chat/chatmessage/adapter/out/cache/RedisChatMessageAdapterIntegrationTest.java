package org.example.chat.chatmessage.adapter.out.cache;

import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import java.util.Set;
import java.util.ArrayList;
import org.example.common.test.config.TestBootApplication;
import config.TestRedisConfig;
import org.example.common.test.testcontainer.RedisTestContainerInitializer;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.example.common.enums.RedisKey.*;
import static org.mockito.BDDMockito.given;

@DataRedisTest(properties = {"spring.data.redis.repositories.enabled=false"})
@ContextConfiguration(
        classes = {TestBootApplication.class, TestRedisConfig.class},
        initializers = RedisTestContainerInitializer.class
)
class RedisChatMessageAdapterIntegrationTest {

    @Autowired
    private RedisChatMessageAdapter sut;

    @Autowired
    private RedisTemplate<String, String> masterHashRedisTemplate;


    @MockitoBean
    private Clock clock;

    private final String ROOM_ID = "000000000000000000000001";
    private final String MESSAGE_ID_1 = "100000000000000000000001";
    private final String MESSAGE_ID_2 = "100000000000000000000002";
    private final String MESSAGE_ID_3 = "100000000000000000000003";
    private final String MESSAGE_ID_4 = "100000000000000000000004";

    private final String WRITER_ID = "writer-1";
    private final String MEMBER_ID = "member-1";
    private final String OTHER_MEMBER_ID = "member-2";

    private final String CONTENT_1 = "첫 번째 메시지";
    private final String CONTENT_2 = "두 번째 메시지";
    private final String CONTENT_3 = "세 번째 메시지";
    private final String CONTENT_4 = "네 번째 메시지";

    private final long UNREAD_BOOST = 100_000_000_000_000L;

    private final LocalDateTime time1 = LocalDateTime.of(2026, 1, 1, 10, 0);
    private final LocalDateTime time2 = LocalDateTime.of(2026, 1, 1, 11, 0);
    private final LocalDateTime time3 = LocalDateTime.of(2026, 1, 1, 12, 0);
    private final LocalDateTime time4 = LocalDateTime.of(2026, 1, 1, 13, 0);

    private final Instant FIXED_NOW = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    void setUp() {
        masterHashRedisTemplate.getConnectionFactory()
                .getConnection()
                .serverCommands()
                .flushDb();
        masterHashRedisTemplate.opsForHash().put(CHAT_ROOM_INFO.keyFor(ROOM_ID), "id", ROOM_ID);

        given(clock.nowMs()).willReturn(FIXED_NOW.toEpochMilli());
    }

    @Nested
    @DisplayName("save")
    class SaveTest {

        @Test
        @DisplayName("메시지를 저장하면 message zset, access zset, room msgCnt, 작성자 상태, dirty 표시를 갱신한다")
        void save() {
            // given
            ChatMessage message = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1);

            // when
            sut.save(message);

            // then: save 직후 access score는 message createdAt 기준
            String messageAccessKey = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID);
            Double accessScoreAfterSave = masterHashRedisTemplate.opsForZSet()
                    .score(messageAccessKey, MESSAGE_ID_1);

            assertThat(accessScoreAfterSave).isNotNull();
            assertThat(accessScoreAfterSave.longValue()).isEqualTo(message.createdAtEpochMillis());

            // then: message zset 조회
            List<ChatMessage> latest = sut.listLatestMessages(ROOM_ID, 10);

            assertThat(latest)
                    .extracting(ChatMessage::getId)
                    .containsExactly(MESSAGE_ID_1);

            assertThat(latest.get(0).getContent()).isEqualTo(CONTENT_1);

            // then: listLatest 호출 후 access score는 Clock 기준으로 갱신됨
            Double accessScoreAfterRead = masterHashRedisTemplate.opsForZSet()
                    .score(messageAccessKey, MESSAGE_ID_1);

            assertThat(accessScoreAfterRead).isNotNull();
            assertThat(accessScoreAfterRead.longValue()).isEqualTo(FIXED_NOW.toEpochMilli());

            String roomInfoKey = CHAT_ROOM_INFO.keyFor(ROOM_ID);
            Object msgCnt = masterHashRedisTemplate.opsForHash()
                    .get(roomInfoKey, "msg_cnt");
            Object lastMsgSeq = masterHashRedisTemplate.opsForHash()
                    .get(roomInfoKey, "last_msg_seq");

            assertThat(msgCnt).isEqualTo("1");
            assertThat(lastMsgSeq).isEqualTo("1");

            // then: 작성자는 자기 메시지를 읽은 것으로 본다
            String writerRecentKey = CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(WRITER_ID);
            Double writerRecentScore = masterHashRedisTemplate.opsForZSet()
                    .score(writerRecentKey, ROOM_ID);

            assertThat(writerRecentScore).isNotNull();
            assertThat(writerRecentScore.longValue()).isEqualTo(message.createdAtEpochMillis());
            assertThat(masterHashRedisTemplate.opsForHash().get(CHAT_ROOM_LAST_READ_SEQ.keyFor(ROOM_ID), WRITER_ID))
                    .isEqualTo("1");

            // then: 나머지 멤버 점수는 여기서 건드리지 않고 방만 dirty 로 남긴다
            assertThat(masterHashRedisTemplate.opsForZSet()
                    .score(CHAT_ROOM_ACTIVE_BY_MEMBER_INDEX.keyFor(MEMBER_ID), ROOM_ID)).isNull();
            assertThat(masterHashRedisTemplate.opsForZSet()
                    .score(CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(), ROOM_ID))
                    .isEqualTo((double) message.createdAtEpochMillis());
        }

        @Test
        @DisplayName("같은 메시지를 중복 저장하면 멱등 처리되어 msgCnt가 중복 증가하지 않는다")
        void saveIdempotent() {
            // given
            ChatMessage message = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1);

            // when
            sut.save(message);
            sut.save(message);

            // then
            List<ChatMessage> latest = sut.listLatestMessages(ROOM_ID, 10);

            assertThat(latest)
                    .extracting(ChatMessage::getId)
                    .containsExactly(MESSAGE_ID_1);

            String roomInfoKey = CHAT_ROOM_INFO.keyFor(ROOM_ID);
            Object msgCnt = masterHashRedisTemplate.opsForHash()
                    .get(roomInfoKey, "msg_cnt");
            Object lastMsgSeq = masterHashRedisTemplate.opsForHash()
                    .get(roomInfoKey, "last_msg_seq");

            assertThat(msgCnt).isEqualTo("1");
            assertThat(lastMsgSeq).isEqualTo("1");
        }

        @Test
        @DisplayName("기존 room hash에 watermark가 없으면 msgCnt 다음 값부터 시작한다")
        void saveShouldSeedLastMsgSeqFromLegacyMessageCount() {
            // given
            String roomInfoKey = CHAT_ROOM_INFO.keyFor(ROOM_ID);
            masterHashRedisTemplate.opsForHash().put(roomInfoKey, "msg_cnt", "5");
            ChatMessage message = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1);

            // when
            sut.save(message);

            // then
            assertThat(masterHashRedisTemplate.opsForHash().get(roomInfoKey, "msg_cnt"))
                    .isEqualTo("6");
            assertThat(masterHashRedisTemplate.opsForHash().get(roomInfoKey, "last_msg_seq"))
                    .isEqualTo("6");
        }

        @Test
        @DisplayName("같은 방에 메시지가 여러 건 들어와도 dirty 원소는 하나로 합쳐지고 최신 시각을 남긴다")
        void saveConflatesDirtyRoom() {
            // when
            sut.save(message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1));
            sut.save(message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2));

            // then
            String dirtyKey = CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor();

            assertThat(masterHashRedisTemplate.opsForZSet().size(dirtyKey)).isEqualTo(1);
            assertThat(masterHashRedisTemplate.opsForZSet().score(dirtyKey, ROOM_ID))
                    .isEqualTo((double) message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2).createdAtEpochMillis());
        }

        @Test
        @DisplayName("message가 null이면 NullPointerException을 던진다")
        void saveWithNullMessage() {
            // when & then
            assertThatThrownBy(() -> sut.save(null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("warmUpList / listLatest")
    class WarmUpAndListLatestTest {

        @Test
        @DisplayName("warmUpList는 메시지 목록을 저장하고 listLatest는 최신순으로 조회한다")
        void warmUpListAndListLatest() {
            // given
            ChatMessage oldMessage = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1);
            ChatMessage midMessage = message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2);
            ChatMessage latestMessage = message(MESSAGE_ID_3, CONTENT_3, WRITER_ID, time3);

            sut.warmUpList(List.of(oldMessage, midMessage, latestMessage), ROOM_ID);

            // when
            List<ChatMessage> result = sut.listLatestMessages(ROOM_ID, 2);

            // then
            assertThat(result)
                    .extracting(ChatMessage::getId)
                    .containsExactly(MESSAGE_ID_3, MESSAGE_ID_2);

            assertAccessed(MESSAGE_ID_3);
            assertAccessed(MESSAGE_ID_2);
        }

        @Test
        @DisplayName("캐시를 채울 때 접근 기록을 남기되, 이미 있는 더 최근 기록은 덮지 않는다")
        void warmUpListRecordsAccessWithoutMovingItBack() {
            // given
            String accessKey = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID);
            double newer = FIXED_NOW.toEpochMilli() + 1_000;
            masterHashRedisTemplate.opsForZSet().add(accessKey, MESSAGE_ID_1, newer);
            masterHashRedisTemplate.opsForZSet().add(accessKey, MESSAGE_ID_2, 1);

            // when
            sut.warmUpList(List.of(
                    message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1),
                    message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2),
                    message(MESSAGE_ID_3, CONTENT_3, WRITER_ID, time3)
            ), ROOM_ID);

            // then
            assertThat(masterHashRedisTemplate.opsForZSet().score(accessKey, MESSAGE_ID_1)).isEqualTo(newer);
            assertThat(masterHashRedisTemplate.opsForZSet().score(accessKey, MESSAGE_ID_2)).isEqualTo((double) FIXED_NOW.toEpochMilli());
            assertThat(masterHashRedisTemplate.opsForZSet().score(accessKey, MESSAGE_ID_3)).isEqualTo((double) FIXED_NOW.toEpochMilli());
        }

        @Test
        @DisplayName("메시지가 없으면 빈 목록을 반환한다")
        void listLatestEmpty() {
            // when
            List<ChatMessage> result = sut.listLatestMessages(ROOM_ID, 10);

            // then
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("listPrev")
    class ListPrevTest {

        @Test
        @DisplayName("cursor 시간보다 이전 메시지를 최신순으로 limit만큼 조회한다")
        void listPrev() {
            // given
            ChatMessage message1 = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1);
            ChatMessage message2 = message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2);
            ChatMessage message3 = message(MESSAGE_ID_3, CONTENT_3, WRITER_ID, time3);
            ChatMessage message4 = message(MESSAGE_ID_4, CONTENT_4, WRITER_ID, time4);

            sut.warmUpList(List.of(message1, message2, message3, message4), ROOM_ID);

            // when
            List<ChatMessage> result = sut.listMessagesBefore(
                    ROOM_ID,
                    MESSAGE_ID_4,
                    message4.createdAtEpochMillis(),
                    2
            );

            // then
            assertThat(result)
                    .extracting(ChatMessage::getId)
                    .containsExactly(MESSAGE_ID_3, MESSAGE_ID_2);

            assertAccessed(MESSAGE_ID_3);
            assertAccessed(MESSAGE_ID_2);
        }

        @Test
        @DisplayName("커서와 같은 밀리초에 생성된 메시지도 ID 로 경계를 갈라 빠짐없이 다음 페이지에 나온다")
        void listPrevSameMillisecondBoundary() {
            // given: 같은 밀리초에 세 건
            ChatMessage low = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time2);
            ChatMessage mid = message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2);
            ChatMessage high = message(MESSAGE_ID_3, CONTENT_3, WRITER_ID, time2);
            ChatMessage older = message(MESSAGE_ID_4, CONTENT_4, WRITER_ID, time1);
            sut.warmUpList(List.of(low, mid, high, older), ROOM_ID);

            // when: high 를 커서로 다음 페이지
            List<ChatMessage> result = sut.listMessagesBefore(ROOM_ID, MESSAGE_ID_3, high.createdAtEpochMillis(), 10);

            // then
            assertThat(result).extracting(ChatMessage::getId).containsExactly(MESSAGE_ID_2, MESSAGE_ID_1, MESSAGE_ID_4);
        }

        @Test
        @DisplayName("조회 중 삭제로 본문만 빠진 메시지는 건너뛴다")
        void listSkipsMissingBody() {
            // given
            sut.warmUpList(List.of(message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1), message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2)), ROOM_ID);
            masterHashRedisTemplate.opsForHash().delete(CHAT_MESSAGE_BODY.keyFor(ROOM_ID), MESSAGE_ID_2);

            // when & then
            assertThat(sut.listLatestMessages(ROOM_ID, 10)).extracting(ChatMessage::getId).containsExactly(MESSAGE_ID_1);
        }

        @Test
        @DisplayName("cursor 이전 메시지가 없으면 빈 목록을 반환한다")
        void listPrevEmpty() {
            // given
            ChatMessage message1 = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1);

            sut.warmUpList(List.of(message1), ROOM_ID);

            // when
            List<ChatMessage> result = sut.listMessagesBefore(
                    ROOM_ID,
                    MESSAGE_ID_1,
                    message1.createdAtEpochMillis(),
                    10
            );

            // then
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("hardDelete")
    class HardDeleteTest {

        @Test
        @DisplayName("ID 로 순서·본문·접근 기록에서 그 메시지만 지우고 msg_cnt 를 한 번 줄이며 방을 dirty 로 남긴다(watermark 는 그대로)")
        void hardDeleteApplied() {
            // given
            sut.save(message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1));
            sut.save(message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2));
            long fallbackMsgCreatedAtMs = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1).createdAtEpochMillis();

            // when
            sut.hardDelete(MESSAGE_ID_2, ROOM_ID, fallbackMsgCreatedAtMs);

            // then
            assertThat(sut.listLatestMessages(ROOM_ID, 10)).extracting(ChatMessage::getId).containsExactly(MESSAGE_ID_1);
            assertThat(bodyIds()).containsExactly(MESSAGE_ID_1);
            assertThat(accessIds()).doesNotContain(MESSAGE_ID_2);
            assertThat(msgCnt()).isEqualTo("1");
            assertThat(masterHashRedisTemplate.opsForHash().get(CHAT_ROOM_INFO.keyFor(ROOM_ID), "last_msg_seq")).isEqualTo("2");
            assertThat(masterHashRedisTemplate.opsForZSet().score(CHAT_ROOM_ACTIVITY_RECENT_INDEX.keyFor(), ROOM_ID)).isNotNull();
        }

        @Test
        @DisplayName("A 를 취소해도 같은 방의 저장 대기 중인 B 와 B 의 접근 기록은 그대로 남는다")
        void deleteKeepsOtherPendingMessage() {
            // given: A·B 모두 캐시에만 있고(Kafka 소비 전) MongoDB 에는 없다
            sut.save(message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1));
            sut.save(message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2));

            // when
            sut.hardDelete(MESSAGE_ID_1, ROOM_ID, 0L);

            // then
            assertThat(sut.listLatestMessages(ROOM_ID, 10)).extracting(ChatMessage::getId).containsExactly(MESSAGE_ID_2);
            assertThat(accessIds()).containsExactly(MESSAGE_ID_2);
        }

        @ParameterizedTest(name = "초기 {0}건")
        @ValueSource(ints = {200, 201})
        @DisplayName("오래된 메시지도 ID 로 바로 지운다 — 200·201건 경계에서 본문·접근 기록·msg_cnt·과거 목록이 맞다")
        void hardDeleteOldestAtBoundary(int initialCount) {
            // given
            List<ChatMessage> messages = saveSequential(initialCount);
            ChatMessage oldest = messages.get(0);

            // when
            sut.hardDelete(oldest.getId(), ROOM_ID, 0L);

            // then
            assertThat(messageCount()).isEqualTo(initialCount - 1);
            assertThat(bodyIds()).doesNotContain(oldest.getId()).hasSize(initialCount - 1);
            assertThat(accessIds()).doesNotContain(oldest.getId()).hasSize(initialCount - 1);
            assertThat(msgCnt()).isEqualTo(String.valueOf(initialCount - 1));
            assertThat(sut.listMessagesBefore(ROOM_ID, messages.get(initialCount - 1).getId(), Long.MAX_VALUE, initialCount))
                    .extracting(ChatMessage::getId)
                    .doesNotContain(oldest.getId());
        }

        @Test
        @DisplayName("중복 삭제는 카운터를 다시 줄이지 않는다")
        void duplicateHardDeleteKeepsCounter() {
            // given
            List<ChatMessage> messages = saveSequential(3);

            // when
            sut.hardDelete(messages.get(0).getId(), ROOM_ID, 0L);
            sut.hardDelete(messages.get(0).getId(), ROOM_ID, 0L);

            // then
            assertThat(messageCount()).isEqualTo(2);
            assertThat(msgCnt()).isEqualTo("2");
        }

        @Test
        @DisplayName("원래 캐시에 없던 메시지의 삭제는 캐시와 카운터를 바꾸지 않는다")
        void hardDeleteOfUncachedMessageChangesNothing() {
            // given
            saveSequential(3);

            // when
            sut.hardDelete("1fffffffffffffffffffffff", ROOM_ID, 0L);

            // then
            assertThat(messageCount()).isEqualTo(3);
            assertThat(msgCnt()).isEqualTo("3");
        }

        @Test
        @DisplayName("삭제 직전에 MongoDB 를 읽은 조회 repair 가 늦게 캐시를 채워도 삭제된 메시지는 다시 넣지 않는다")
        void lateWarmUpDoesNotRestoreDeletedMessage() {
            // given
            ChatMessage kept = message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1);
            ChatMessage deleted = message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2);
            sut.hardDelete(MESSAGE_ID_2, ROOM_ID, 0L);

            // when: 삭제 전 스냅샷으로 목록을 채운다
            sut.warmUpList(List.of(kept, deleted), ROOM_ID);

            // then
            assertThat(sut.listLatestMessages(ROOM_ID, 10)).extracting(ChatMessage::getId).containsExactly(MESSAGE_ID_1);
            assertThat(bodyIds()).containsExactly(MESSAGE_ID_1);
        }

        @Test
        @DisplayName("조회는 읽은 메시지의 접근 기록만 남기고, 삭제된 메시지의 기록은 다시 만들지 않는다. 접근 기록이 남아 있어도 삭제 재시도는 카운터를 다시 줄이지 않는다")
        void readTouchesOnlyAliveMessagesAndRetryDoesNotDoubleDecrement() {
            // given: 메시지 2건(msg_cnt 2), 하나를 삭제
            sut.save(message(MESSAGE_ID_1, CONTENT_1, WRITER_ID, time1));
            sut.save(message(MESSAGE_ID_2, CONTENT_2, WRITER_ID, time2));
            sut.hardDelete(MESSAGE_ID_2, ROOM_ID, 0L);

            // when: 조회 뒤, 어떤 경로로든 접근 기록이 남았다고 가정하고 재시도가 온다
            List<ChatMessage> latest = sut.listLatestMessages(ROOM_ID, 10);
            assertThat(accessIds()).containsExactly(MESSAGE_ID_1);
            masterHashRedisTemplate.opsForZSet().add(CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID), MESSAGE_ID_2, 1);
            sut.hardDelete(MESSAGE_ID_2, ROOM_ID, 0L);

            // then
            assertThat(latest).extracting(ChatMessage::getId).containsExactly(MESSAGE_ID_1);
            assertThat(msgCnt()).isEqualTo("1");
        }

        @Test
        @DisplayName("스크립트 결과가 알 수 없는 값이면 RuntimeException을 던진다")
        void hardDeleteUnknownResult() {
            // when & then
            assertThatThrownBy(() -> sut.hardDelete("", ROOM_ID, 0L))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("[redis] chatmessage delete failed");
        }
    }


    private ChatMessage message(String id, String content, String writerId, LocalDateTime createdAt) {
        return ChatMessage.create(id, ROOM_ID, writerId, content, createdAt);
    }

    private void assertAccessed(String messageId) {
        String messageAccessKey = CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID);

        Double score = masterHashRedisTemplate.opsForZSet()
                .score(messageAccessKey, messageId);

        assertThat(score).isNotNull();
    }

    private List<ChatMessage> saveSequential(int count) {
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ChatMessage message = message(String.format("2%023x", i), "메시지-" + i, WRITER_ID, time1.plusSeconds(i));
            sut.save(message);
            messages.add(message);
        }
        return messages;
    }

    private long messageCount() {
        Long count = masterHashRedisTemplate.opsForZSet().zCard(CHAT_MESSAGE_ORDER.keyFor(ROOM_ID));
        return count == null ? 0 : count;
    }

    private Set<Object> bodyIds() {
        return masterHashRedisTemplate.opsForHash().keys(CHAT_MESSAGE_BODY.keyFor(ROOM_ID));
    }

    private Set<String> accessIds() {
        Set<String> ids = masterHashRedisTemplate.opsForZSet().range(CHAT_MESSAGE_ACCESS_BY_ROOM_INDEX.keyFor(ROOM_ID), 0, -1);
        return ids == null ? Set.of() : ids;
    }

    private Object msgCnt() {
        return masterHashRedisTemplate.opsForHash().get(CHAT_ROOM_INFO.keyFor(ROOM_ID), "msg_cnt");
    }
}
