package org.example.websocket.gateway.websocket.adapter.out.config

import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class MonitorConfig {

    @Bean
    fun metricsCommonTags(@Value("\${app.instance-id}") instanceId: String): MeterRegistryCustomizer<MeterRegistry> =
        MeterRegistryCustomizer { registry -> registry.config().commonTags("instanceId", instanceId) }
}
