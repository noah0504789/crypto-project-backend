package org.example.market.catalog.application.service

import org.assertj.core.api.Assertions.assertThat
import org.example.market.catalog.application.cache.MarketCacheNames
import org.example.market.catalog.application.event.MarketCatalogChangedBroadcastEvent
import org.example.market.catalog.application.port.`in`.MarketEventHandler
import org.example.market.catalog.application.port.`in`.MarketQueryUseCase
import org.example.market.catalog.application.port.out.MarketPersistencePort
import org.example.market.catalog.domain.model.Market
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.cache.CacheManager
import org.springframework.cache.annotation.EnableCaching
import org.springframework.cache.concurrent.ConcurrentMapCacheManager
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig

@SpringJUnitConfig(MarketCacheIntegrationTest.CacheTestConfig::class)
class MarketCacheIntegrationTest {

    @Autowired
    private lateinit var queries: MarketQueryUseCase

    @Autowired
    private lateinit var eventHandler: MarketEventHandler

    @MockitoBean
    private lateinit var persistencePort: MarketPersistencePort

    @Test
    @DisplayName("활성 마켓은 한 번만 읽어 캐시하고, 카탈로그 변경 이벤트를 받으면 다시 읽는다")
    fun cachesUntilCatalogChanges() {
        val markets = listOf(Market.rehydrate(1L, "KRW-BTC", "BTC", "비트코인", "Bitcoin", true, null, null))
        given(persistencePort.findAllEnabledOrderByIdAsc()).willReturn(markets)

        assertThat(queries.getMarkets()).isEqualTo(markets)
        assertThat(queries.getMarkets()).isEqualTo(markets)
        verify(persistencePort, times(1)).findAllEnabledOrderByIdAsc()

        eventHandler.handle(MarketCatalogChangedBroadcastEvent.of(), "tx-1")
        queries.getMarkets()
        verify(persistencePort, times(2)).findAllEnabledOrderByIdAsc()
    }

    @Configuration
    @EnableCaching
    @Import(MarketQueryService::class, MarketEventService::class)
    class CacheTestConfig {

        @Bean
        fun cacheManager(): CacheManager = ConcurrentMapCacheManager(MarketCacheNames.MARKETS)
    }
}
