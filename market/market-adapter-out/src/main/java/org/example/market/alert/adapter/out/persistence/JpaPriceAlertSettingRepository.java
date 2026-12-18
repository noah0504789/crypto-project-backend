package org.example.market.alert.adapter.out.persistence;

import org.example.market.alert.application.service.result.MyPriceAlertSettingResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface JpaPriceAlertSettingRepository extends JpaRepository<JpaPriceAlertSetting, Long> {

    @Query("""
            select new org.example.market.alert.application.service.result.MyPriceAlertSettingResult(
                m.marketCode, s.enabled, s.targetChangeRate
            )
            from JpaPriceAlertSetting s
            join s.market m
            where s.userPublicId = :userPublicId
              and m.enabled = true
            """)
    List<MyPriceAlertSettingResult> findMySettingsOfEnabledMarkets(
            @Param("userPublicId") UUID userPublicId
    );

    @Query("""
            select s
            from JpaPriceAlertSetting s
            join fetch s.market m
            where s.userPublicId = :userPublicId
              and m.marketCode in :marketCodes
            """)
    List<JpaPriceAlertSetting> findAllByUserPublicIdAndMarketCodeIn(
            @Param("userPublicId") UUID userPublicId,
            @Param("marketCodes") Set<String> marketCodes
    );

    @Query("""
            select s
            from JpaPriceAlertSetting s
            where s.userPublicId = :userPublicId
              and s.market.id in :marketIds
            """)
    List<JpaPriceAlertSetting> findAllByUserPublicIdAndMarketIdIn(
            @Param("userPublicId") UUID userPublicId,
            @Param("marketIds") Set<Long> marketIds
    );

    @Query("""
            select p.userPublicId
            from JpaPriceAlertSetting p
            join p.market m
            where m.marketCode = :marketCode
              and p.targetChangeRate = :targetChangeRate
              and p.enabled = true
            """)
    List<UUID> findReceiverIdsByMarketCodeAndTargetChangeRate(
            @Param("marketCode") String marketCode,
            @Param("targetChangeRate") BigDecimal targetChangeRate
    );
}
