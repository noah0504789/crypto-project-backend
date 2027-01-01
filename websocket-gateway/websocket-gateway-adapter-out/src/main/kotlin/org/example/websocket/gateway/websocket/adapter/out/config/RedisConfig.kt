package org.example.websocket.gateway.websocket.adapter.out.config

import io.lettuce.core.ReadFrom
import io.lettuce.core.resource.ClientResources
import org.example.common.properties.AppRedisProperties
import org.example.common.redis.support.RedisConnectionFactorySupport
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.data.redis.RedisProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.StringRedisTemplate

@Configuration
class RedisConfig {

    @Bean
    fun masterRedisConnectionFactory(
        clientResources: ClientResources,
        redisProperties: RedisProperties,
        appRedisProperties: AppRedisProperties,
    ): RedisConnectionFactory =
        RedisConnectionFactorySupport.createClusterConnectionFactory(
            clientResources,
            redisProperties,
            appRedisProperties,
            ReadFrom.MASTER,
        )

    @Bean
    fun stringRedisTemplate(
        @Qualifier("masterRedisConnectionFactory") masterRedisConnectionFactory: RedisConnectionFactory,
    ) = StringRedisTemplate(masterRedisConnectionFactory)

    @Bean
    fun redisTemplate(
        @Qualifier("masterRedisConnectionFactory") cf: RedisConnectionFactory,
    ): RedisTemplate<String, String> = RedisConnectionFactorySupport.createStringRedisTemplate(cf)
}
