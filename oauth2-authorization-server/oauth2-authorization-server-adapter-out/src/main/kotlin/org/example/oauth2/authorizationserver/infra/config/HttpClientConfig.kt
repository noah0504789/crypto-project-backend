package org.example.oauth2.authorizationserver.infra.config

import org.example.common.properties.JwtProperties
import org.springframework.boot.web.client.RestTemplateBuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.client.RestTemplate
import java.time.Duration

@Configuration
class HttpClientConfig {

    @Bean
    fun jwtRestTemplate(builder: RestTemplateBuilder, jwtProperties: JwtProperties): RestTemplate =
        builder
            .connectTimeout(Duration.ofMillis(jwtProperties.connectTimeoutMs().toLong()))
            .readTimeout(Duration.ofMillis(jwtProperties.readTimeoutMs().toLong()))
            .build()
}
