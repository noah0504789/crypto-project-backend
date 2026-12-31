package org.example.configserver.adapter.`in`.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.security.KeyFactory

@Configuration
class SecurityConfig {

    @Bean
    fun rsaKeyFactory(): KeyFactory = KeyFactory.getInstance("RSA")
}
