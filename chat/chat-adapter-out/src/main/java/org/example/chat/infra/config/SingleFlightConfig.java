package org.example.chat.infra.config;

import org.example.common.util.singleflight.SingleFlight;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SingleFlightConfig {

    @Bean
    public SingleFlight singleFlight() {
        return new SingleFlight();
    }
}
