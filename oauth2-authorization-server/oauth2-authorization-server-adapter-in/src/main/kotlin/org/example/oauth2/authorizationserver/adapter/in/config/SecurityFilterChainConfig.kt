package org.example.oauth2.authorizationserver.adapter.`in`.config

import jakarta.servlet.http.HttpServletResponse
import org.example.oauth2.authorizationserver.adapter.`in`.web.CustomAuthenticationSuccessHandler
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configurers.OAuth2AuthorizationServerConfigurer
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.AuthenticationFailureHandler

@Configuration
class SecurityFilterChainConfig {

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        @Qualifier("customOAuth2AuthorizationService") authorizationService: OAuth2AuthorizationService,
        registeredClientRepository: RegisteredClientRepository,
        tokenGenerator: OAuth2TokenGenerator<*>,
        authenticationSuccessHandler: CustomAuthenticationSuccessHandler,
    ): SecurityFilterChain {
        val configurer = OAuth2AuthorizationServerConfigurer()

        return http
            .securityMatcher(configurer.endpointsMatcher)
            .csrf { it.disable() }
            .with(configurer) { auth ->
                auth
                    .authorizationService(authorizationService)
                    .registeredClientRepository(registeredClientRepository)
                    .clientAuthentication { it.errorResponseHandler(clientAuthenticationFailureHandler()) }
                    .tokenGenerator(tokenGenerator)
                    .tokenEndpoint { it.accessTokenResponseHandler(authenticationSuccessHandler) }
            }
            .build()
    }

    private fun clientAuthenticationFailureHandler() = AuthenticationFailureHandler { _, response, exception ->
        log.warn("[auth] client authentication failed. reason={}", exception.message)
        response.status = HttpServletResponse.SC_UNAUTHORIZED
    }
}
