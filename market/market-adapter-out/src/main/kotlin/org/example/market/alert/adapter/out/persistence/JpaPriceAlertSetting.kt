package org.example.market.alert.adapter.out.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.example.common.id.annotation.SnowflakeId
import org.example.common.jpa.BaseEntity
import org.example.market.alert.domain.model.PriceAlertSetting
import org.example.market.catalog.adapter.out.persistence.JpaMarket
import java.math.BigDecimal
import java.util.UUID

@Entity
@Table(
    name = "price_alert_setting",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_price_alert_setting_user_public_id_market_id",
            columnNames = ["user_public_id", "market_id"],
        ),
    ],
    indexes = [Index(name = "idx_price_alert_setting_market_id", columnList = "market_id")],
)
class JpaPriceAlertSetting private constructor(
    @Column(name = "user_public_id", nullable = false)
    val userPublicId: UUID,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "market_id", nullable = false)
    val market: JpaMarket,

    @Column(name = "enabled", nullable = false)
    private var enabled: Boolean,

    targetChangeRate: BigDecimal,
) : BaseEntity() {

    @Id
    @SnowflakeId
    val id: Long? = null

    val isEnabled: Boolean
        get() = enabled

    @Column(name = "target_change_rate", nullable = false, precision = 5, scale = 4)
    var targetChangeRate: BigDecimal = targetChangeRate
        protected set

    fun toDomain(): PriceAlertSetting = PriceAlertSetting.rehydrate(
        id,
        userPublicId,
        market.id!!,
        enabled,
        targetChangeRate,
        createdAt,
        updatedAt,
    )

    fun update(setting: PriceAlertSetting) {
        enabled = setting.isEnabled
        targetChangeRate = setting.targetChangeRate
    }

    companion object {

        @JvmStatic
        fun fromDomain(setting: PriceAlertSetting, market: JpaMarket): JpaPriceAlertSetting =
            JpaPriceAlertSetting(setting.userPublicId, market, setting.isEnabled, setting.targetChangeRate)
    }
}
