package org.example.market.alert.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PriceAlertSettingUnitTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 1, 12, 0);

    @Test
    @DisplayName("변화율 범위의 양 끝값을 허용하고 변경 시간을 갱신한다")
    void createAndChange_shouldAllowBoundaryRates() {
        PriceAlertSetting setting = PriceAlertSetting.create(USER_ID, 1L, false, BigDecimal.ZERO, CREATED_AT);
        LocalDateTime changedAt = CREATED_AT.plusMinutes(1);

        assertThat(setting.getId()).isNull();
        assertThat(setting.getUserPublicId()).isEqualTo(USER_ID);
        assertThat(setting.getMarketId()).isEqualTo(1L);
        assertThat(setting.isEnabled()).isFalse();
        assertThat(setting.getTargetChangeRate()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(setting.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(setting.getUpdatedAt()).isEqualTo(CREATED_AT);

        setting.change(true, new BigDecimal("1.00"), changedAt);

        assertThat(setting.isEnabled()).isTrue();
        assertThat(setting.getTargetChangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(setting.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(setting.getUpdatedAt()).isEqualTo(changedAt);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"-0.0001", "1.0001"})
    @DisplayName("범위를 벗어나거나 비어 있는 변화율은 생성과 변경을 모두 거부한다")
    void createAndChange_shouldRejectInvalidRates(String value) {
        BigDecimal invalidRate = value == null ? null : new BigDecimal(value);
        PriceAlertSetting setting = PriceAlertSetting.create(USER_ID, 1L, true, BigDecimal.ONE, CREATED_AT);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> PriceAlertSetting.create(USER_ID, 1L, true, invalidRate, CREATED_AT));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> setting.change(false, invalidRate, CREATED_AT.plusMinutes(1)));

        assertThat(setting.isEnabled()).isTrue();
        assertThat(setting.getTargetChangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(setting.getUpdatedAt()).isEqualTo(CREATED_AT);
    }
}
