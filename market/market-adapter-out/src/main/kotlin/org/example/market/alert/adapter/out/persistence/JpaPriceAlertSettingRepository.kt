package org.example.market.alert.adapter.out.persistence

import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.math.BigDecimal
import java.util.UUID

interface JpaPriceAlertSettingRepository : JpaRepository<JpaPriceAlertSetting, Long> {

    @Query(
        """
        select new org.example.market.alert.application.service.result.MyPriceAlertSettingResult(
            m.marketCode, s.enabled, s.targetChangeRate
        )
        from JpaPriceAlertSetting s
        join s.market m
        where s.userPublicId = :userPublicId
          and m.enabled = true
        """,
    )
    fun findMySettingsOfEnabledMarkets(@Param("userPublicId") userPublicId: UUID): List<MyPriceAlertSettingResult>

    @Query(
        """
        select s
        from JpaPriceAlertSetting s
        join fetch s.market m
        where s.userPublicId = :userPublicId
          and m.marketCode in :marketCodes
        """,
    )
    fun findAllByUserPublicIdAndMarketCodeIn(
        @Param("userPublicId") userPublicId: UUID,
        @Param("marketCodes") marketCodes: Set<String>,
    ): List<JpaPriceAlertSetting>

    @Query(
        """
        select s
        from JpaPriceAlertSetting s
        where s.userPublicId = :userPublicId
          and s.market.id in :marketIds
        """,
    )
    fun findAllByUserPublicIdAndMarketIdIn(
        @Param("userPublicId") userPublicId: UUID,
        @Param("marketIds") marketIds: Set<Long>,
    ): List<JpaPriceAlertSetting>

    @Query(
        """
        select p.userPublicId
        from JpaPriceAlertSetting p
        join p.market m
        where m.marketCode = :marketCode
          and p.targetChangeRate = :targetChangeRate
          and p.enabled = true
        """,
    )
    fun findReceiverIdsByMarketCodeAndTargetChangeRate(
        @Param("marketCode") marketCode: String,
        @Param("targetChangeRate") targetChangeRate: BigDecimal,
    ): List<UUID>
}
