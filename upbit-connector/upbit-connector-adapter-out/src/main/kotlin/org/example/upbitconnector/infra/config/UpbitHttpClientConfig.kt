package org.example.upbitconnector.infra.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import reactor.netty.http.client.HttpClient

@Configuration
class UpbitHttpClientConfig {

    @Bean
    fun upbitHttpClient(): HttpClient = HttpClient.create()
}
