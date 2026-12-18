package org.example.market.alert.application.service;

import lombok.RequiredArgsConstructor;
import org.example.market.alert.application.port.in.PriceAlertSettingQueryUseCase;
import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort;
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PriceAlertSettingQueryService implements PriceAlertSettingQueryUseCase {

    private final PriceAlertSettingPersistencePort priceAlertSettingPersistencePort;

    @Override
    public List<MyPriceAlertSettingResult> getMySettings(UUID userPublicId) {
        return priceAlertSettingPersistencePort.findMySettings(userPublicId);
    }

    @Override
    public List<UUID> findReceiverIds(String marketCode, BigDecimal targetChangeRate) {
        if (marketCode == null || marketCode.isBlank() || targetChangeRate == null) {
            return List.of();
        }

        return priceAlertSettingPersistencePort.findReceiverIds(marketCode, targetChangeRate);
    }
}
