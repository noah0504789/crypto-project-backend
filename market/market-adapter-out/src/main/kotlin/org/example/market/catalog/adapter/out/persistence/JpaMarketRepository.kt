package org.example.market.catalog.adapter.out.persistence

import org.springframework.data.jpa.repository.JpaRepository

interface JpaMarketRepository : JpaRepository<JpaMarket, Long> {

    fun findAllByEnabledTrueOrderByIdAsc(): List<JpaMarket>

    fun findAllByMarketCodeInAndEnabledTrue(marketCodes: Set<String>): List<JpaMarket>
}
