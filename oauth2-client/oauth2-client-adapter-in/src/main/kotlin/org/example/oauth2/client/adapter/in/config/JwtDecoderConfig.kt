package org.example.oauth2.client.adapter.`in`.config

import org.example.common.properties.JwtProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder

@Configuration
class JwtDecoderConfig {

    @Bean("authServerJwtDecoder")
    fun authServerJwtDecoder(jwtProperties: JwtProperties): JwtDecoder =
        NimbusJwtDecoder.withJwkSetUri(jwtProperties.jwksUri).build()
}
