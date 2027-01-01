package org.example.market.alert.adapter.out.persistence

import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import org.example.market.alert.domain.model.PriceAlertSetting
import org.example.market.catalog.adapter.out.persistence.JpaMarketRepository
import org.springframework.stereotype.Repository
import java.math.BigDecimal
import java.util.UUID

@Repository
class JpaPriceAlertSettingAdapter(
    private val priceAlertSettingRepository: JpaPriceAlertSettingRepository,
    private val marketRepository: JpaMarketRepository,
) : PriceAlertSettingPersistencePort {

    override fun findMySettings(userPublicId: UUID): List<MyPriceAlertSettingResult> =
        priceAlertSettingRepository.findMySettingsOfEnabledMarkets(userPublicId)

    override fun findReceiverIds(marketCode: String, targetChangeRate: BigDecimal): List<UUID> {
        if (marketCode.isBlank()) return emptyList()

        return priceAlertSettingRepository.findReceiverIdsByMarketCodeAndTargetChangeRate(marketCode, targetChangeRate)
    }

    override fun findEnabledMarketIdsByCodes(codes: Set<String>): Map<String, Long> {
        if (codes.isEmpty()) return emptyMap()

        return marketRepository.findAllByMarketCodeInAndEnabledTrue(codes).associate { it.marketCode to it.id!! }
    }

    override fun findSettingsByCodes(userPublicId: UUID, codes: Set<String>): Map<String, PriceAlertSetting> {
        if (codes.isEmpty()) return emptyMap()

        return priceAlertSettingRepository.findAllByUserPublicIdAndMarketCodeIn(userPublicId, codes)
            .associate { it.market.marketCode to it.toDomain() }
    }

    override fun findSettingsByMarketIds(userPublicId: UUID, marketIds: Set<Long>): Map<Long, PriceAlertSetting> {
        if (marketIds.isEmpty()) return emptyMap()

        // 종목은 프록시로만 참조하고 ID 만 읽어 종목 SELECT 가 나가지 않는다.
        return priceAlertSettingRepository.findAllByUserPublicIdAndMarketIdIn(userPublicId, marketIds)
            .associate { it.market.id!! to it.toDomain() }
    }

    override fun saveAll(settings: List<PriceAlertSetting>) {
        val newEntities = mutableListOf<JpaPriceAlertSetting>()

        for (setting in settings) {
            val id = setting.id
            if (id == null) {
                val market = marketRepository.getReferenceById(setting.marketId)
                newEntities += JpaPriceAlertSetting.fromDomain(setting, market)
            } else {
                // 일괄 조회한 엔티티를 같은 트랜잭션에서 재사용해 추가 SELECT 없이 변경을 반영한다.
                priceAlertSettingRepository.getReferenceById(id).update(setting)
            }
        }

        if (newEntities.isNotEmpty()) {
            priceAlertSettingRepository.saveAll(newEntities)
        }
    }

    override fun deleteAllByIds(ids: List<Long>) {
        priceAlertSettingRepository.deleteAllByIdInBatch(ids)
    }
}
