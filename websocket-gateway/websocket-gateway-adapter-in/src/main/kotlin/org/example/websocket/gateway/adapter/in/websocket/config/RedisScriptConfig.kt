package org.example.websocket.gateway.adapter.`in`.websocket.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.script.RedisScript

@Configuration
class RedisScriptConfig {

    @Bean("chatMessageRateLimit_lua")
    fun chatMessageRateLimit(): RedisScript<Long> =
        RedisScript.of(ClassPathResource("META-INF/scripts/chatMessageRateLimit.lua"), Long::class.javaObjectType)
}
