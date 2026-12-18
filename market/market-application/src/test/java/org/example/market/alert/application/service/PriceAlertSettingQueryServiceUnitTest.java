package org.example.market.alert.application.service;

import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort;
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PriceAlertSettingQueryServiceUnitTest {

    @Mock
    private PriceAlertSettingPersistencePort priceAlertSettingPersistencePort;

    private PriceAlertSettingQueryService sut;

    @BeforeEach
    void setUp() {
        sut = new PriceAlertSettingQueryService(priceAlertSettingPersistencePort);
    }

    @Test
    @DisplayName("getMySettings(): 활성 종목의 내 설정을 영속성 포트에서 한 번에 받아 그대로 돌려준다(종목 재조회 없음)")
    void getMySettings_returnsSettingsFromSingleQuery() {
        UUID userPublicId = UUID.randomUUID();
        List<MyPriceAlertSettingResult> settings = List.of(
                new MyPriceAlertSettingResult("KRW-BTC", true, new BigDecimal("0.03")),
                new MyPriceAlertSettingResult("KRW-ETH", false, new BigDecimal("0.05"))
        );
        when(priceAlertSettingPersistencePort.findMySettings(userPublicId)).thenReturn(settings);

        List<MyPriceAlertSettingResult> results = sut.getMySettings(userPublicId);

        assertThat(results).isEqualTo(settings);
        verify(priceAlertSettingPersistencePort).findMySettings(userPublicId);
    }
}
