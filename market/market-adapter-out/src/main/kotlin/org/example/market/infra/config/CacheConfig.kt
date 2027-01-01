package org.example.market.infra.config

import com.github.benmanes.caffeine.cache.Caffeine
import org.example.market.catalog.application.cache.MarketCacheNames
import org.springframework.cache.CacheManager
import org.springframework.cache.annotation.EnableCaching
import org.springframework.cache.caffeine.CaffeineCacheManager
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Duration

@EnableCaching
@Configuration
class CacheConfig {

    @Bean
    fun cacheManager(): CacheManager = CaffeineCacheManager(MarketCacheNames.MARKETS).apply {
        setCaffeine(
            Caffeine.newBuilder()
                .maximumSize(200)
                .expireAfterWrite(Duration.ofDays(30)),
        )
    }
}
