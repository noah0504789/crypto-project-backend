package org.example.market.alert.adapter.out.persistence;

import org.example.market.catalog.adapter.out.persistence.JpaMarket;
import org.example.market.catalog.adapter.out.persistence.JpaMarketRepository;
import lombok.RequiredArgsConstructor;
import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort;
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult;
import org.example.market.alert.domain.model.PriceAlertSetting;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class JpaPriceAlertSettingAdapter implements PriceAlertSettingPersistencePort {

    private final JpaPriceAlertSettingRepository priceAlertSettingRepository;
    private final JpaMarketRepository marketRepository;

    @Override
    public List<MyPriceAlertSettingResult> findMySettings(UUID userPublicId) {
        return priceAlertSettingRepository.findMySettingsOfEnabledMarkets(userPublicId);
    }

    @Override
    public List<UUID> findReceiverIds(String marketCode, BigDecimal targetChangeRate) {
        if (marketCode == null || marketCode.isBlank() || targetChangeRate == null) {
            return List.of();
        }

        return priceAlertSettingRepository.findReceiverIdsByMarketCodeAndTargetChangeRate(marketCode, targetChangeRate);
    }

    @Override
    public Map<String, Long> findEnabledMarketIdsByCodes(Set<String> codes) {
        if (codes.isEmpty()) {
            return Map.of();
        }

        return marketRepository.findAllByMarketCodeInAndEnabledTrue(codes)
                .stream()
                .collect(Collectors.toMap(JpaMarket::getMarketCode, JpaMarket::getId));
    }

    @Override
    public Map<String, PriceAlertSetting> findSettingsByCodes(UUID userPublicId, Set<String> codes) {
        if (codes.isEmpty()) {
            return Map.of();
        }

        return priceAlertSettingRepository.findAllByUserPublicIdAndMarketCodeIn(userPublicId, codes)
                .stream()
                .collect(Collectors.toMap(
                        setting -> setting.getMarket().getMarketCode(),
                        JpaPriceAlertSetting::toDomain
                ));
    }

    @Override
    public Map<Long, PriceAlertSetting> findSettingsByMarketIds(UUID userPublicId, Set<Long> marketIds) {
        if (marketIds.isEmpty()) {
            return Map.of();
        }

        // 종목은 프록시로만 참조하고 ID 만 읽어 종목 SELECT 가 나가지 않는다.
        return priceAlertSettingRepository.findAllByUserPublicIdAndMarketIdIn(userPublicId, marketIds)
                .stream()
                .collect(Collectors.toMap(
                        setting -> setting.getMarket().getId(),
                        JpaPriceAlertSetting::toDomain
                ));
    }

    @Override
    public void saveAll(List<PriceAlertSetting> settings) {
        List<JpaPriceAlertSetting> newEntities = new ArrayList<>();
        for (PriceAlertSetting setting : settings) {
            if (setting.getId() == null) {
                JpaMarket market = marketRepository.getReferenceById(setting.getMarketId());
                newEntities.add(JpaPriceAlertSetting.fromDomain(setting, market));
            } else {
                // 일괄 조회한 엔티티를 같은 트랜잭션에서 재사용해 추가 SELECT 없이 변경을 반영한다.
                priceAlertSettingRepository.getReferenceById(setting.getId()).update(setting);
            }
        }

        if (!newEntities.isEmpty()) {
            priceAlertSettingRepository.saveAll(newEntities);
        }
    }

    @Override
    public void deleteAllByIds(List<Long> ids) {
        priceAlertSettingRepository.deleteAllByIdInBatch(ids);
    }
}
