package org.example.oauth2.authorizationserver.infra.config

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import io.lettuce.core.resource.ClientResources
import io.lettuce.core.tracing.MicrometerTracing
import io.micrometer.observation.ObservationRegistry
import org.example.common.properties.AppRedisProperties
import org.example.common.redis.support.RedisConnectionFactorySupport
import org.springframework.boot.autoconfigure.data.redis.RedisProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.data.redis.support.collections.RedisSet
import java.time.Duration

@Configuration
class RedisConfig {

    @Bean
    fun clientResources(observationRegistry: ObservationRegistry): ClientResources =
        ClientResources.builder()
            .tracing(MicrometerTracing(observationRegistry, "spring-data-redis"))
            .build()

    @Bean
    fun redisConnectionFactory(
        clientResources: ClientResources,
        redisProperties: RedisProperties,
        appRedisProperties: AppRedisProperties,
    ): RedisConnectionFactory =
        RedisConnectionFactorySupport.createClusterConnectionFactory(
            clientResources,
            redisProperties,
            appRedisProperties,
        )

    @Bean
    fun stringRedisTemplate(factory: RedisConnectionFactory) = StringRedisTemplate(factory)

    @Bean
    fun redisSetCache(): Cache<String, RedisSet<String>> =
        Caffeine.newBuilder()
            .maximumSize(1_000)
            .expireAfterAccess(Duration.ofDays(3))
            .build()

    @Bean("storeRefreshToken_lua")
    fun storeRefreshToken(): RedisScript<Boolean> = luaScript("storeRefreshToken")

    @Bean("storeTokens_lua")
    fun storeTokens(): RedisScript<Boolean> = luaScript("storeTokens")

    @Bean("deleteTokens_lua")
    fun deleteTokens(): RedisScript<Boolean> = luaScript("deleteTokens")

    private fun luaScript(name: String): RedisScript<Boolean> =
        RedisScript.of(ClassPathResource("META-INF/scripts/$name.lua"), Boolean::class.javaObjectType)
}
