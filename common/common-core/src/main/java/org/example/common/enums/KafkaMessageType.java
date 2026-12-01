package org.example.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Kafka {@code __TypeId__} 헤더에 싣는 논리 이름. 소비자는 {@code spring.json.type.mapping}으로 이 이름을 클래스에 매핑한다.
 * 이벤트 클래스 이름·패키지와 분리된 wire 계약이므로, 값을 바꾸면 이미 발행된 메시지와 Outbox·DLQ 행이 읽히지 않는다.
 */
@Getter
@AllArgsConstructor
public enum KafkaMessageType {

    UPBIT_TICKER("upbit.ticker.v1"),
    PRICE_ALERT_DETECTED("price.alert.detected.v1"),
    CHAT_MESSAGE_PERSIST("chat.message.persist.v1"),
    CHAT_MESSAGE_BROADCAST("chat.message.broadcast.v1"),
    CHAT_ROOM_BADGE_BROADCAST("chat.room.badge.broadcast.v1"),

    CHAT_ROOM_ACTIVE("chat.room.active.v1"),
    CHAT_ROOM_CACHE_SAVE("chat.room.cache.save.v1"),
    CHAT_ROOM_CACHE_UPDATE("chat.room.cache.update.v1"),
    CHAT_ROOM_CACHE_DELETE("chat.room.cache.delete.v1"),
    CHAT_ROOM_CACHE_INFO_INVALIDATE("chat.room.cache.info-invalidate.v1"),
    CHAT_ROOM_CACHE_ACTIVITY_INVALIDATE("chat.room.cache.activity-invalidate.v1"),

    CHAT_MESSAGE_PERSIST_DLQ("chat.message.persist.dlq.v1"),
    CHAT_ROOM_ACTIVE_DLQ("chat.room.active.dlq.v1"),
    CHAT_ROOM_CACHE_SAVE_DLQ("chat.room.cache.save.dlq.v1"),
    CHAT_ROOM_CACHE_UPDATE_DLQ("chat.room.cache.update.dlq.v1"),
    CHAT_ROOM_CACHE_DELETE_DLQ("chat.room.cache.delete.dlq.v1"),
    CHAT_ROOM_CACHE_INFO_INVALIDATE_DLQ("chat.room.cache.info-invalidate.dlq.v1"),
    CHAT_ROOM_CACHE_ACTIVITY_INVALIDATE_DLQ("chat.room.cache.activity-invalidate.dlq.v1"),

    MARKET_CATALOG_CHANGED_BROADCAST("market.catalog.changed.broadcast.v1"),

    NOTIFICATION_SAVE("notification.save.v1"),
    NOTIFICATION_WEB_BROADCAST("notification.web.broadcast.v1");

    private final String value;
}
