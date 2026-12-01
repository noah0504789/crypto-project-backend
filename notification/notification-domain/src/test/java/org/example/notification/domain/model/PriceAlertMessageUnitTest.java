package org.example.notification.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PriceAlertMessageUnitTest {

    @ParameterizedTest
    @CsvSource({
            "0.05, 5.0% 상승",
            "-0.037, 3.7% 하락",
            ", 0.0% 상승",
            "0.0041353383, 0.4% 상승"
    })
    @DisplayName("상승·하락·null 변화율을 기존 문구로 표시하고 본문과 조각의 텍스트가 일치한다")
    void create_shouldFormatRateAndJoinMessageParts(Double changeRate, String rateAndDirection) {
        PriceAlertMessage message = PriceAlertMessage.create("KRW-BTC", 2_671_000D, 2_660_000D, 5, changeRate);

        assertThat(message.title()).isEqualTo("가격 알림");
        assertThat(message.message())
                .isEqualTo("KRW-BTC 현재가 2,671,000원, 최근 5분간 평균가 2,660,000원 대비 " + rateAndDirection + "했습니다.")
                .isEqualTo(String.join("", message.messageParts().stream()
                        .map(NotificationMessagePart::text)
                        .toList()));
    }

    @Test
    @DisplayName("금액은 원 단위로 반올림하고 기존 굵기와 줄바꿈 속성을 유지한다")
    void create_shouldRoundPricesAndPreserveRichText() {
        PriceAlertMessage message = PriceAlertMessage.create("KRW-BTC", 2_671_000.6D, 2_660_000.4D, 5, 0.05);

        assertThat(message.messageParts()).containsExactly(
                new NotificationMessagePart("KRW-BTC", true, false),
                new NotificationMessagePart(" 현재가 ", false, false),
                new NotificationMessagePart("2,671,001원", true, false),
                new NotificationMessagePart(", 최근 5분간 평균가 ", false, false),
                new NotificationMessagePart("2,660,000원", true, false),
                new NotificationMessagePart(" 대비 ", false, false),
                new NotificationMessagePart("5.0%", true, false),
                new NotificationMessagePart(" ", false, false),
                new NotificationMessagePart("상승", true, false),
                new NotificationMessagePart("했습니다.", false, false)
        );
    }

    @Test
    @DisplayName("마켓 코드가 null이어도 기존 일반 텍스트 표기를 유지한다")
    void create_shouldPreservePlainTextWhenMarketCodeIsNull() {
        PriceAlertMessage message = PriceAlertMessage.create(null, 2_671_000D, 2_660_000D, 5, 0.05);

        assertThat(message.message())
                .isEqualTo("null 현재가 2,671,000원, 최근 5분간 평균가 2,660,000원 대비 5.0% 상승했습니다.");
    }
}
