package org.example.chat.infra.config

import org.example.common.util.singleflight.SingleFlight
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class SingleFlightConfig {

    @Bean
    fun singleFlight(): SingleFlight = SingleFlight()
}
