package org.example.market.alert.application.service

import org.example.market.alert.application.port.`in`.PriceAlertSettingQueryUseCase
import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.util.UUID

@Service
class PriceAlertSettingQueryService(
    private val priceAlertSettingPersistencePort: PriceAlertSettingPersistencePort,
) : PriceAlertSettingQueryUseCase {

    override fun getMySettings(userPublicId: UUID): List<MyPriceAlertSettingResult> =
        priceAlertSettingPersistencePort.findMySettings(userPublicId)

    override fun findReceiverIds(marketCode: String, targetChangeRate: BigDecimal): List<UUID> {
        if (marketCode.isBlank()) return emptyList()

        return priceAlertSettingPersistencePort.findReceiverIds(marketCode, targetChangeRate)
    }
}
