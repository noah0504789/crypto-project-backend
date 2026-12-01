package org.example.notification.domain.model;

import java.util.List;
import java.util.stream.Collectors;

public final class PriceAlertMessage {

    private static final String TITLE = "가격 알림";

    private final List<NotificationMessagePart> messageParts;

    private PriceAlertMessage(List<NotificationMessagePart> messageParts) {
        this.messageParts = messageParts;
    }

    public static PriceAlertMessage create(String marketCode, Double price, Double averagePrice, Integer averageInterval, Double changeRate) {
        double changeRatePercent = changeRate == null ? 0 : changeRate * 100;
        String directionText = changeRatePercent >= 0 ? "상승" : "하락";
        String formattedRate = "%.1f%%".formatted(Math.abs(changeRatePercent));
        String formattedPrice = "%,.0f".formatted(price);
        String formattedAveragePrice = "%,.0f".formatted(averagePrice);
        String averageIntervalText = averageInterval + "분간";

        return new PriceAlertMessage(List.of(
                NotificationMessagePart.bold(String.valueOf(marketCode)),
                NotificationMessagePart.plain(" 현재가 "),
                NotificationMessagePart.bold(formattedPrice + "원"),
                NotificationMessagePart.plain(", 최근 " + averageIntervalText + " 평균가 "),
                NotificationMessagePart.bold(formattedAveragePrice + "원"),
                NotificationMessagePart.plain(" 대비 "),
                NotificationMessagePart.bold(formattedRate),
                NotificationMessagePart.plain(" "),
                NotificationMessagePart.bold(directionText),
                NotificationMessagePart.plain("했습니다.")
        ));
    }

    public String title() {
        return TITLE;
    }

    public String message() {
        return messageParts.stream()
                .map(NotificationMessagePart::text)
                .collect(Collectors.joining());
    }

    public List<NotificationMessagePart> messageParts() {
        return messageParts;
    }
}
