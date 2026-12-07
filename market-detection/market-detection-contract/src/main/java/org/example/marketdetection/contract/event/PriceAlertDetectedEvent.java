package org.example.marketdetection.contract.event;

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
