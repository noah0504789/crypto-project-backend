package org.example.marketdetection.contract.event;

import lombok.Builder;

@Builder
public record PriceAlertDetectedEvent(
        String code,
        Double price,
        Long occurredAtMs,
        Integer avgInterval,
        Double avgPrice,
        Double changeRate,
        String threshold
) {
}
