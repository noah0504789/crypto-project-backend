package org.example.apigateway.config

import org.example.common.properties.FrontendProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.reactive.CorsConfigurationSource
import org.springframework.web.cors.reactive.CorsWebFilter
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource

@Configuration
class CorsConfig(private val frontendProperties: FrontendProperties) {

    @Bean
    fun corsConfiguration(): CorsConfiguration = CorsConfiguration().apply {
        addAllowedOrigin(frontendProperties.origin)
        addAllowedMethod(HttpMethod.OPTIONS)
        addAllowedMethod(HttpMethod.GET)
        addAllowedMethod(HttpMethod.POST)
        addAllowedMethod(HttpMethod.PUT)
        addAllowedMethod(HttpMethod.PATCH)
        addAllowedMethod(HttpMethod.DELETE)
        addAllowedHeader("*")
        allowCredentials = true
        addExposedHeader("Authorization")
        addExposedHeader("Set-Cookie")
        addExposedHeader("X-RateLimit-Remaining")
        addExposedHeader("X-RateLimit-Replenish-Rate")
        addExposedHeader("X-RateLimit-Burst-Capacity")
        addExposedHeader("X-RateLimit-Requested-Tokens")
        setMaxAge(3600L)
    }

    @Bean
    fun corsConfigurationSource(corsConfiguration: CorsConfiguration): CorsConfigurationSource =
        UrlBasedCorsConfigurationSource().apply { registerCorsConfiguration("/**", corsConfiguration) }

    @Bean
    fun corsWebFilter(corsConfigurationSource: CorsConfigurationSource): CorsWebFilter = CorsWebFilter(corsConfigurationSource)
}
