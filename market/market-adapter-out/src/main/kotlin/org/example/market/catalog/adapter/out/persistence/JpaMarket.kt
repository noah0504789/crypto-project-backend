package org.example.market.catalog.adapter.out.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.example.common.jpa.BaseEntity
import org.example.market.catalog.domain.model.Market

@Entity
@Table(
    name = "market",
    uniqueConstraints = [UniqueConstraint(name = "uk_markets_market_code", columnNames = ["market_code"])],
)
class JpaMarket private constructor(
    marketCode: String,
    symbol: String,
    koreanName: String,
    englishName: String,

    @Column(nullable = false)
    private var enabled: Boolean,
) : BaseEntity() {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null

    @Column(name = "market_code", nullable = false, length = 30)
    var marketCode: String = marketCode
        protected set

    @Column(nullable = false, length = 20)
    var symbol: String = symbol
        protected set

    @Column(name = "korean_name", nullable = false, length = 50)
    var koreanName: String = koreanName
        protected set

    @Column(name = "english_name", nullable = false, length = 80)
    var englishName: String = englishName
        protected set

    val isEnabled: Boolean
        get() = enabled

    fun toDomain(): Market = Market.rehydrate(
        id!!,
        marketCode,
        symbol,
        koreanName,
        englishName,
        enabled,
        createdAt,
        updatedAt,
    )

    fun update(marketCode: String, symbol: String, koreanName: String, englishName: String, enabled: Boolean) {
        this.marketCode = marketCode
        this.symbol = symbol
        this.koreanName = koreanName
        this.englishName = englishName
        this.enabled = enabled
    }

    companion object {

        @JvmStatic
        fun create(
            marketCode: String,
            symbol: String,
            koreanName: String,
            englishName: String,
            enabled: Boolean,
        ): JpaMarket = JpaMarket(marketCode, symbol, koreanName, englishName, enabled)
    }
}
