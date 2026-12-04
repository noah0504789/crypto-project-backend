package org.example.market.alert.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PriceAlertSetting {

    private static final BigDecimal MIN_CHANGE_RATE = BigDecimal.ZERO;
    private static final BigDecimal MAX_CHANGE_RATE = BigDecimal.ONE;

    private Long id;
    private UUID userPublicId;
    private Long marketId;
    private boolean enabled;
    private BigDecimal targetChangeRate;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static PriceAlertSetting create(UUID userPublicId, Long marketId, boolean enabled, BigDecimal targetChangeRate, LocalDateTime now) {
        validateTargetChangeRate(targetChangeRate);
        return rehydrate(null, userPublicId, marketId, enabled, targetChangeRate, now, now);
    }

    public void change(boolean enabled, BigDecimal targetChangeRate, LocalDateTime now) {
        validateTargetChangeRate(targetChangeRate);
        this.enabled = enabled;
        this.targetChangeRate = targetChangeRate;
        this.updatedAt = now;
    }

    public static PriceAlertSetting rehydrate(
            Long id,
            UUID userPublicId,
            Long marketId,
            boolean enabled,
            BigDecimal targetChangeRate,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        return PriceAlertSetting.builder()
                .id(id)
                .userPublicId(userPublicId)
                .marketId(marketId)
                .enabled(enabled)
                .targetChangeRate(targetChangeRate)
                .createdAt(createdAt)
                .updatedAt(updatedAt)
                .build();
    }

    private static void validateTargetChangeRate(BigDecimal targetChangeRate) {
        if (targetChangeRate == null
                || targetChangeRate.compareTo(MIN_CHANGE_RATE) < 0
                || targetChangeRate.compareTo(MAX_CHANGE_RATE) > 0) {
            throw new IllegalArgumentException("targetChangeRate must be between 0 and 1");
        }
    }
}
