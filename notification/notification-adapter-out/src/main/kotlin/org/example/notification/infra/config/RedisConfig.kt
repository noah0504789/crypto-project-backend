package org.example.notification.infra.config

import io.lettuce.core.ReadFrom
import io.lettuce.core.resource.ClientResources
import org.example.common.properties.AppRedisProperties
import org.example.common.redis.support.RedisConnectionFactorySupport
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.data.redis.RedisProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.script.RedisScript

/**
 * notification 서비스 Redis 설정.
 *
 * 알림 정보만 캐싱하므로 replica 라우팅 없이 master 커넥션만 사용한다.
 * cluster 커넥션/템플릿 생성은 [RedisConnectionFactorySupport] 공통 로직을 재사용한다.
 */
@Configuration
class RedisConfig {

    @Bean
    fun masterRedisConnectionFactory(
        clientResources: ClientResources,
        redisProperties: RedisProperties,
        appRedisProperties: AppRedisProperties,
    ): RedisConnectionFactory = RedisConnectionFactorySupport.createClusterConnectionFactory(
        clientResources,
        redisProperties,
        appRedisProperties,
        ReadFrom.MASTER,
    )

    @Bean("redisTemplate")
    @Primary
    fun redisTemplate(
        @Qualifier("masterRedisConnectionFactory") masterRedisConnectionFactory: RedisConnectionFactory,
    ): RedisTemplate<String, String> =
        RedisConnectionFactorySupport.createStringRedisTemplate(masterRedisConnectionFactory)

    @Bean("masterHashRedisTemplate")
    fun masterHashRedisTemplate(
        @Qualifier("masterRedisConnectionFactory") masterRedisConnectionFactory: RedisConnectionFactory,
    ): RedisTemplate<String, String> =
        RedisConnectionFactorySupport.createStringRedisTemplate(masterRedisConnectionFactory)

    @Bean("warmUpNotification_lua")
    fun warmUpNotification(): RedisScript<Boolean> = script("warmUpNotification")

    @Bean("invalidateNotification_lua")
    fun invalidateNotification(): RedisScript<Boolean> = script("invalidateNotification")

    private fun script(name: String): RedisScript<Boolean> =
        RedisScript.of(ClassPathResource("META-INF/scripts/$name.lua"), Boolean::class.javaObjectType)
}
