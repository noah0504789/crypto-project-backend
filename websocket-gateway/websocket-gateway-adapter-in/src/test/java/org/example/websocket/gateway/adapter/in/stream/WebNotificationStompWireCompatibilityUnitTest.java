package org.example.websocket.gateway.adapter.in.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.properties.ApiPathProperties;
import org.example.notification.contract.event.WebNotificationBroadcastEvent;
import org.example.websocket.gateway.adapter.in.websocket.config.StompConfig;
import org.example.websocket.gateway.notification.adapter.out.stomp.payload.StompWebNotificationPayload;
import org.example.websocket.gateway.notification.application.service.command.WebNotificationCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.messaging.Message;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * notification-contract 타입이 STOMP 응답까지 그대로 나간다. 프런트(src/types/notification.ts)가 읽는 모양을 고정한다.
 */
class WebNotificationStompWireCompatibilityUnitTest {

    private final ObjectMapper kafkaObjectMapper = new ObjectMapper();
    private final KafkaWebsocketGatewayBinder binder = new KafkaWebsocketGatewayBinder();

    private MessageConverter stompMessageConverter;

    @BeforeEach
    void setUp() {
        ObjectMapper bootObjectMapper = Jackson2ObjectMapperBuilder.json().build();
        StompConfig stompConfig = new StompConfig(
                new ThreadPoolTaskExecutor(),
                new ThreadPoolTaskExecutor(),
                new ThreadPoolTaskExecutor(),
                bootObjectMapper,
                new ApiPathProperties(null, null, null, null, null, null, null, null, null, null, null)
        );
        List<MessageConverter> converters = new ArrayList<>();
        stompConfig.configureMessageConverters(converters);
        stompMessageConverter = converters.get(0);
    }

    @Test
    @DisplayName("가격 알림의 본문 조각 순서·강조·줄바꿈과 가격 데이터 필드가 프런트 형식 그대로 나간다")
    void priceAlert_keepsFrontendWireFormat() throws Exception {
        // given
        String kafkaPayload = """
                {
                  "payload": {
                    "type": "PRICE_ALERT",
                    "title": "가격 알림",
                    "body": "KRW-XRP 가격이 5% 올랐습니다.",
                    "createdAtMs": 1757000000123,
                    "link": "/markets/KRW-XRP",
                    "messageParts": [
                      {"text": "KRW-XRP", "bold": true, "lineBreakAfter": false},
                      {"text": " 가격이 5% 올랐습니다.", "bold": false, "lineBreakAfter": true},
                      {"text": "현재가 812.5", "bold": false, "lineBreakAfter": false}
                    ],
                    "data": {
                      "code": "KRW-XRP",
                      "price": 812.5,
                      "avgPrice": 773.8,
                      "avgInterval": 5,
                      "changeRate": 0.05,
                      "threshold": "PERCENT_5",
                      "occurredAtMs": 1757000000000
                    }
                  },
                  "notificationId": "notification-1",
                  "partitionKey": "receiver-1"
                }
                """;

        // when
        String stompJson = toStompJson(kafkaPayload);

        // then
        JSONAssert.assertEquals("""
                {
                  "notificationId": "notification-1",
                  "type": "PRICE_ALERT",
                  "title": "가격 알림",
                  "body": "KRW-XRP 가격이 5% 올랐습니다.",
                  "createdAtMs": 1757000000123,
                  "link": "/markets/KRW-XRP",
                  "messageParts": [
                    {"text": "KRW-XRP", "bold": true, "lineBreakAfter": false},
                    {"text": " 가격이 5% 올랐습니다.", "bold": false, "lineBreakAfter": true},
                    {"text": "현재가 812.5", "bold": false, "lineBreakAfter": false}
                  ],
                  "data": {
                    "code": "KRW-XRP",
                    "price": 812.5,
                    "avgPrice": 773.8,
                    "avgInterval": 5,
                    "changeRate": 0.05,
                    "threshold": "PERCENT_5",
                    "occurredAtMs": 1757000000000
                  }
                }
                """, stompJson, JSONCompareMode.STRICT);
    }

    @Test
    @DisplayName("링크·본문 조각·데이터가 없는 알림은 link·data를 null로, messageParts를 빈 배열로 보낸다")
    void systemNotification_keepsNullAndEmptyFields() throws Exception {
        // given
        String kafkaPayload = """
                {
                  "payload": {
                    "type": "SYSTEM",
                    "title": "점검 안내",
                    "body": "새벽 3시에 점검합니다.",
                    "createdAtMs": 1757000000000,
                    "link": null,
                    "messageParts": null,
                    "data": null
                  },
                  "notificationId": "notification-2",
                  "partitionKey": "receiver-1"
                }
                """;

        // when
        String stompJson = toStompJson(kafkaPayload);

        // then
        JSONAssert.assertEquals("""
                {
                  "notificationId": "notification-2",
                  "type": "SYSTEM",
                  "title": "점검 안내",
                  "body": "새벽 3시에 점검합니다.",
                  "createdAtMs": 1757000000000,
                  "link": null,
                  "messageParts": [],
                  "data": null
                }
                """, stompJson, JSONCompareMode.STRICT);
    }

    private String toStompJson(String kafkaPayload) throws Exception {
        WebNotificationBroadcastEvent event = kafkaObjectMapper.readValue(kafkaPayload, WebNotificationBroadcastEvent.class);
        AtomicReference<WebNotificationCommand> command = new AtomicReference<>();
        binder.webNotificationBroadcastEventConsumer((received, txId) -> command.set(received))
                .accept(MessageBuilder.withPayload(event).build());
        StompWebNotificationPayload payload = StompWebNotificationPayload.from(command.get());
        Message<?> message = stompMessageConverter.toMessage(payload, null);
        return new String((byte[]) message.getPayload(), StandardCharsets.UTF_8);
    }
}
