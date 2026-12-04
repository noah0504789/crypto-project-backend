package org.example.market.catalog.application.event;

import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.market.application.event.MarketCatalogChangedBroadcastEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarketCatalogChangedBroadcastEventUnitTest {

    @Test
    @DisplayName("마켓 카탈로그 변경 이벤트는 브로드캐스트 레인으로 발행한다")
    void getDispatchType_shouldReturnBroadcast() {
        MarketCatalogChangedBroadcastEvent event = MarketCatalogChangedBroadcastEvent.of();

        assertThat(event.getDispatchType()).isEqualTo(OutboxDispatchType.BROADCAST);
    }

    @Test
    @DisplayName("Outbox와 Kafka가 사용하는 카탈로그 이벤트 타입 이름을 유지한다")
    void getMessageType_shouldKeepExistingKafkaTypeId() {
        assertThat(MarketCatalogChangedBroadcastEvent.of().getMessageType())
                .isEqualTo("org.example.market.application.event.MarketCatalogChangedBroadcastEvent");
    }
}
