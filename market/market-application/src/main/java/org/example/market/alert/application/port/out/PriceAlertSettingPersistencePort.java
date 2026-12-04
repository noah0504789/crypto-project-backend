package org.example.market.alert.application.port.out;

import org.example.market.alert.domain.model.PriceAlertSetting;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface PriceAlertSettingPersistencePort {

    List<PriceAlertSetting> findAllByUserPublicId(UUID userPublicId);

    List<UUID> findReceiverIds(String marketCode, BigDecimal targetChangeRate);

    Map<String, Long> findEnabledMarketIdsByCodes(Set<String> codes);

    Map<String, PriceAlertSetting> findSettingsByCodes(UUID userPublicId, Set<String> codes);

    void saveAll(List<PriceAlertSetting> settings);

    void deleteAllByIds(List<Long> ids);
}
