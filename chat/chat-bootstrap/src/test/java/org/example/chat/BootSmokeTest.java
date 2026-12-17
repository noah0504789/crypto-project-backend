package org.example.chat;

import org.example.common.dlq.application.port.out.DlqLease;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.example.chat.chatmessage.application.port.in.ChatMessageCommandUseCase;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.application.service.command.ChatMessageSaveCommand;
import org.example.chat.chatroom.application.port.in.ChatRoomCommandUseCase;
import org.example.chat.chatroom.application.service.command.ChatRoomActivityCommand;
import org.example.chat.chatroom.application.service.command.ChatRoomCreateCommand;
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.test.testcontainer.KafkaTestContainerInitializer;
import org.example.common.test.testcontainer.MongoDBTestContainerInitializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import org.example.chat.chatmessage.application.port.in.ChatMessageEventHandler;
import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessagePersistDlqEvent;
import org.example.chat.chatmessage.application.event.dlq.ChatMessageDlqEventList;
import org.example.common.dlq.application.port.out.DlqEventListPublishPort;
import org.example.common.dlq.application.port.in.DlqRecordUseCase;
import org.example.common.dlq.adapter.out.mongo.MongoDlqRelayAdapter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.time.Instant;
import javax.sql.DataSource;
import java.time.LocalDateTime;

import static com.mongodb.client.model.Filters.eq;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"grpc.server.port=0", "mongo.db=test"})
@ContextConfiguration(initializers = {MongoDBTestContainerInitializer.class, KafkaTestContainerInitializer.class})
class BootSmokeTest {

    @MockitoBean RedissonClient redissonClient;
    @MockitoBean ChatMessageCachePort cache;
    @MockitoBean ChatRoomCachePort roomCache;
    @Autowired ApplicationContext context;
    @Autowired MongoTemplate mongo;
    @Autowired ChatRoomPersistencePort rooms;
    @Autowired ChatRoomCommandUseCase roomCommands;
    @Autowired ChatMessagePersistencePort messages;
    @Autowired ChatMessageCommandUseCase commands;

    private final String room = new ObjectId().toHexString();
    private final String writer = "writer";

    private ChatMessageSaveCommand command() {
        return new ChatMessageSaveCommand(new ObjectId().toHexString(), room, writer, "hello", "client");
    }

    private void createRoom() {
        rooms.create(ChatRoom.create(room, writer, room, "description", ChatRoomCategory.FREE, LocalDateTime.now()));
    }

    @Autowired ChatMessageEventHandler handler;
    @Autowired ObjectMapper mapper;
    @Autowired DlqEventListPublishPort dlqAdapter;
    @Autowired DlqRecordUseCase dlqRecord;

    @Test
    @DisplayName("MySQL 없이 세 이벤트를 먼저 확정하고, 저장 이벤트를 다시 받아도 한 번만 저장한다")
    void persistsOnlyWhenConsumed() throws Exception {
        assertThat(context.getBeansOfType(DataSource.class)).isEmpty();
        createRoom();
        commands.save(command());
        verify(cache).save(any());
        assertThat(messages.listLatestMessages(room, 10)).isEmpty();
        assertThat(rooms.findById(room).orElseThrow().getMsgCnt()).isZero();
        List<Document> rows = mongo.getCollection("outbox").find(eq("stream.key", room)).into(new java.util.ArrayList<>());
        assertThat(rows).extracting(row -> row.getString("eventType")).containsExactlyInAnyOrder(
                "chat.message.persist.v1", "chat.message.broadcast.v1", "chat.room.badge.broadcast.v1");
        assertThat(rows).extracting(row -> row.getString("transactionId")).containsOnly(rows.get(0).getString("transactionId"));
        Document persist = rows.stream().filter(row -> "chat.message.persist.v1".equals(row.getString("eventType"))).findFirst().orElseThrow();
        ChatMessagePersistEvent event = mapper.readValue(persist.getString("payload"), ChatMessagePersistEvent.class);
        handler.handleBatch(List.of(event), persist.getString("transactionId"));
        handler.handleBatch(List.of(event), persist.getString("transactionId"));
        assertThat(messages.listLatestMessages(room, 10)).hasSize(1);
        assertThat(rooms.findById(room).orElseThrow().getMsgCnt()).isOne();
    }

    @Test
    @DisplayName("DLQ 선점이 만료되면 새 소유자만 기록하고 먼저 완료된 소비 결과를 보존한다")
    void guardsDlqLeaseAndConsumerCompletion() throws Exception {
        createRoom();
        commands.save(command());
        Document persist = mongo.getCollection("outbox").find(com.mongodb.client.model.Filters.and(
                eq("stream.key", room), eq("eventType", "chat.message.persist.v1"))).first();
        ChatMessagePersistEvent event = mapper.readValue(persist.getString("payload"), ChatMessagePersistEvent.class);
        dlqAdapter.publish(ChatMessageDlqEventList.of(new ChatMessagePersistDlqEvent(event.payload(),"retry")));
        MongoDlqRelayAdapter dlq = new MongoDlqRelayAdapter(mongo.getCollection("outbox"));
        Instant now = Instant.now().plusSeconds(1);
        DlqLease lease = dlq.claim(now, now.plusSeconds(1));
        assertThat(lease.message().partitionKey()).isEqualTo(event.payload().id());
        assertThat(dlq.claim(now, now.plusSeconds(1))).isNull();
        DlqLease next = dlq.claim(now.plusSeconds(2),now.plusSeconds(3));
        assertThat(dlq.finish(lease, true)).isFalse();
        dlqRecord.complete(next.message().id());
        assertThat(dlq.finish(next, true)).isFalse();
        dlqRecord.fail(next.message().id(),"late");
        assertThat(mongo.getCollection("outbox").find(eq("_id",next.message().id())).first().getString("status")).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("방 생성 커밋 뒤 캐시 장애 보정과 읽음 위치도 Mongo Outbox에 기록한다")
    void writesRoomEventsAfterCommit() {
        // 생성 직후 한 번만 실패시킨다. 뒤이은 activity 의 캐시 반영까지 실패하면 보정 이벤트가 하나 더 쌓인다.
        doThrow(new IllegalStateException("redis unavailable")).doNothing().when(roomCache).updateLastReadSeq(any(), any(), any());
        roomCommands.create(new ChatRoomCreateCommand(
                writer, room, "description", ChatRoomCategory.FREE));
        MongoCollection<Document> outbox = mongo.getCollection("outbox");
        Document repair = outbox.find(eq("eventType", "chat.room.member-activity-cache.invalidate.v1")).first();
        assertThat(repair).isNotNull();
        String id = repair.getString("aggregateId");
        assertThat(rooms.findById(id)).isPresent();
        roomCommands.activity(new ChatRoomActivityCommand(id, writer, 1L, 100L));
        assertThat(outbox.countDocuments(eq("aggregateId", id))).isEqualTo(2);
    }

    @Test
    @DisplayName("중간에 이벤트 저장이 실패하면 세 건 모두 롤백하고 캐시에도 쓰지 않는다")
    void rollback() {
        createRoom();
        MongoCollection<Document> rows = mongo.getCollection("outbox");
        String index = rows.createIndex(Indexes.ascending("stream.key"),
                new IndexOptions().unique(true).partialFilterExpression(eq("stream.key", room)));
        try {
            assertThatThrownBy(() -> commands.save(command())).isInstanceOf(RuntimeException.class);
            assertThat(rows.countDocuments(eq("stream.key", room))).isZero();
            verify(cache, never()).save(any());
        } finally {
            rows.dropIndex(index);
        }
    }
}
