package org.example.market.alert.application.port.`in`

import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import java.math.BigDecimal
import java.util.UUID

interface PriceAlertSettingQueryUseCase {
    fun getMySettings(userPublicId: UUID): List<MyPriceAlertSettingResult>
    fun findReceiverIds(marketCode: String, targetChangeRate: BigDecimal): List<UUID>
}
