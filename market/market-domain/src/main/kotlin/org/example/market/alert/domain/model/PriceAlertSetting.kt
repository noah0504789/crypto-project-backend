package org.example.market.alert.domain.model

import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.UUID

class PriceAlertSetting private constructor(
    val id: Long?,
    val userPublicId: UUID,
    val marketId: Long,
    isEnabled: Boolean,
    targetChangeRate: BigDecimal,
    val createdAt: LocalDateTime?,
    updatedAt: LocalDateTime?,
) {

    var isEnabled: Boolean = isEnabled
        private set

    var targetChangeRate: BigDecimal = targetChangeRate
        private set

    var updatedAt: LocalDateTime? = updatedAt
        private set

    fun change(enabled: Boolean, targetChangeRate: BigDecimal?, now: LocalDateTime) {
        this.targetChangeRate = validTargetChangeRate(targetChangeRate)
        this.isEnabled = enabled
        this.updatedAt = now
    }

    companion object {

        private val VALID_CHANGE_RATES = BigDecimal.ZERO..BigDecimal.ONE

        @JvmStatic
        fun create(
            userPublicId: UUID,
            marketId: Long,
            enabled: Boolean,
            targetChangeRate: BigDecimal?,
            now: LocalDateTime,
        ): PriceAlertSetting =
            rehydrate(null, userPublicId, marketId, enabled, validTargetChangeRate(targetChangeRate), now, now)

        @JvmStatic
        fun rehydrate(
            id: Long?,
            userPublicId: UUID,
            marketId: Long,
            enabled: Boolean,
            targetChangeRate: BigDecimal,
            createdAt: LocalDateTime?,
            updatedAt: LocalDateTime?,
        ): PriceAlertSetting =
            PriceAlertSetting(id, userPublicId, marketId, enabled, targetChangeRate, createdAt, updatedAt)

        private fun validTargetChangeRate(targetChangeRate: BigDecimal?): BigDecimal {
            require(targetChangeRate != null && targetChangeRate in VALID_CHANGE_RATES) {
                "targetChangeRate must be between 0 and 1"
            }

            return targetChangeRate
        }
    }
}
