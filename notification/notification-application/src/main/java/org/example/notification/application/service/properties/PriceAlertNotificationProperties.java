package org.example.notification.application.service.properties;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * recipientChunkSize: 저장 이벤트 한 건에 담는 수신자 수. 이벤트 크기에 상한을 두고, 묶음을 파티션에 흩어 병렬로 저장한다.
 */
@Validated
@ConfigurationProperties(prefix = "notification.price-alert")
public record PriceAlertNotificationProperties(
        @NotNull Duration maxEventAge,
        @NotNull @Positive Integer recipientChunkSize
) {
}
