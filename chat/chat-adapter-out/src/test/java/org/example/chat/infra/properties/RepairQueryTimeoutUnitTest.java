package org.example.chat.infra.properties;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessage;
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessageRepositoryImpl;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoom;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomMembership;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomMembershipRepositoryImpl;
import org.example.chat.chatroom.adapter.out.persistence.MongoChatRoomRepositoryImpl;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class RepairQueryTimeoutUnitTest {

    private static final Duration QUERY_TIMEOUT = Duration.ofMillis(345);

    private final ObjectId roomId = new ObjectId("000000000000000000000001");

    private MongoTemplate primary;
    private MongoTemplate secondary;
    private MongoChatRoomRepositoryImpl rooms;
    private MongoChatRoomMembershipRepositoryImpl memberships;
    private MongoChatMessageRepositoryImpl messages;

    @BeforeEach
    void setUp() {
        primary = mock(MongoTemplate.class);
        secondary = mock(MongoTemplate.class);
        ChatCacheRepairProperties properties = new ChatCacheRepairProperties(QUERY_TIMEOUT, Duration.ofSeconds(1));

        rooms = new MongoChatRoomRepositoryImpl(primary, secondary, mock(Clock.class), properties);
        memberships = new MongoChatRoomMembershipRepositoryImpl(primary, properties);
        messages = new MongoChatMessageRepositoryImpl(primary, secondary, properties);
    }

    @Test
    @DisplayName("repair 가 부르는 방 조회에는 조회 시간 제한이 걸린다")
    void roomQueries() {
        // when
        rooms.findByIdAndDeletedFalseFromPrimary(roomId);
        rooms.listByIdsAndDeletedFalse(List.of(roomId));
        rooms.listPopularRooms(ChatRoomCategory.values()[0], 0, 10);
        rooms.listPopularRoomsAfter(ChatRoomCategory.values()[0], roomId.toHexString(), 1L, 10);

        // then
        ArgumentCaptor<Query> primaryQueries = ArgumentCaptor.forClass(Query.class);
        verify(primary).findOne(primaryQueries.capture(), eq(MongoChatRoom.class));
        verify(primary, times(2)).find(primaryQueries.capture(), eq(MongoChatRoom.class));
        ArgumentCaptor<Query> secondaryQueries = ArgumentCaptor.forClass(Query.class);
        verify(secondary).find(secondaryQueries.capture(), eq(MongoChatRoom.class));

        assertBounded(primaryQueries.getAllValues());
        assertBounded(secondaryQueries.getAllValues());
    }

    @Test
    @DisplayName("repair 가 부르는 membership 조회에는 조회 시간 제한이 걸린다")
    void membershipQuery() {
        // when
        memberships.listMemberships("member-1");

        // then
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(primary).find(query.capture(), eq(MongoChatRoomMembership.class));
        assertBounded(query.getAllValues());
    }

    @Test
    @DisplayName("repair 가 부르는 메시지 조회와 최신 메시지 집계에는 조회 시간 제한이 걸린다")
    void messageQueries() {
        // given
        given(primary.aggregate(any(Aggregation.class), eq(MongoChatMessage.class), eq(MongoChatMessage.class)))
                .willReturn(new AggregationResults<>(List.of(), new Document()));

        // when
        messages.listLatestMessages(roomId, 10);
        messages.listMessagesBefore(roomId, roomId, Instant.EPOCH, 10);
        messages.listLatestMessagesByRoomIds(List.of(roomId));

        // then
        ArgumentCaptor<Query> primaryQuery = ArgumentCaptor.forClass(Query.class);
        verify(primary).find(primaryQuery.capture(), eq(MongoChatMessage.class));
        ArgumentCaptor<Query> secondaryQuery = ArgumentCaptor.forClass(Query.class);
        verify(secondary).find(secondaryQuery.capture(), eq(MongoChatMessage.class));
        assertBounded(primaryQuery.getAllValues());
        assertBounded(secondaryQuery.getAllValues());

        ArgumentCaptor<Aggregation> aggregation = ArgumentCaptor.forClass(Aggregation.class);
        verify(primary).aggregate(aggregation.capture(), eq(MongoChatMessage.class), eq(MongoChatMessage.class));
        assertThat(aggregation.getValue().getOptions().getMaxTime()).isEqualTo(QUERY_TIMEOUT);
    }

    private void assertBounded(List<Query> queries) {
        assertThat(queries)
                .isNotEmpty()
                .allSatisfy(query -> assertThat(query.getMeta().getMaxTimeMsec()).isEqualTo(QUERY_TIMEOUT.toMillis()));
    }
}
