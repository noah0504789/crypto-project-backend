package org.example.market.alert.application.port.out;

import org.example.market.alert.application.service.result.MyPriceAlertSettingResult;
import org.example.market.alert.domain.model.PriceAlertSetting;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface PriceAlertSettingPersistencePort {

    /** 활성 종목의 내 설정만 종목 코드와 함께 한 번에 읽는다(꺼진 알림 포함). */
    List<MyPriceAlertSettingResult> findMySettings(UUID userPublicId);

    List<UUID> findReceiverIds(String marketCode, BigDecimal targetChangeRate);

    Map<String, Long> findEnabledMarketIdsByCodes(Set<String> codes);

    /** 종목 코드로 내 설정을 찾는다. 비활성 종목의 설정도 포함한다(삭제용). */
    Map<String, PriceAlertSetting> findSettingsByCodes(UUID userPublicId, Set<String> codes);

    /** 이미 아는 종목 ID 로 내 설정을 찾아 종목 ID 별로 돌려준다(종목 조인 없음). */
    Map<Long, PriceAlertSetting> findSettingsByMarketIds(UUID userPublicId, Set<Long> marketIds);

    void saveAll(List<PriceAlertSetting> settings);

    void deleteAllByIds(List<Long> ids);
}
