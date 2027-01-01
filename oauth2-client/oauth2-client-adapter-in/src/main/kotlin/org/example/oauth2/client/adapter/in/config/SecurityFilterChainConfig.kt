package org.example.oauth2.client.adapter.`in`.config

import org.example.common.properties.ApiPathProperties
import org.example.oauth2.client.adapter.`in`.oidc.CustomOidcUserService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.AuthenticationFailureHandler
import org.springframework.security.web.authentication.AuthenticationSuccessHandler
import org.springframework.security.web.authentication.logout.HeaderWriterLogoutHandler
import org.springframework.security.web.authentication.logout.LogoutHandler
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler
import org.springframework.security.web.header.writers.ClearSiteDataHeaderWriter

@Configuration
class SecurityFilterChainConfig {

    @Bean
    fun oauth2FilterChain(
        http: HttpSecurity,
        apiPathProperties: ApiPathProperties,
        requestResolver: OAuth2AuthorizationRequestResolver,
        customOidcUserService: CustomOidcUserService,
        redisOAuth2AuthorizedClientService: OAuth2AuthorizedClientService,
        statelessOAuth2AuthorizedClientRepository: OAuth2AuthorizedClientRepository,
        customOAuth2LoginSuccessHandler: AuthenticationSuccessHandler,
        customOAuth2LoginFailureHandler: AuthenticationFailureHandler,
        customLogoutSuccessHandler: LogoutSuccessHandler,
    ): SecurityFilterChain = http
        .securityMatcher(
            apiPathProperties.oauth2.authorizationPattern,
            apiPathProperties.oauth2.loginCallbackPattern,
            apiPathProperties.auth.pattern,
        )
        .csrf { it.disable() }
        .cors(Customizer.withDefaults())
        .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
        .authorizeHttpRequests { it.anyRequest().permitAll() }
        .oauth2Login { oauth2 ->
            oauth2
                .authorizedClientService(redisOAuth2AuthorizedClientService)
                .authorizedClientRepository(statelessOAuth2AuthorizedClientRepository)
                .authorizationEndpoint { it.authorizationRequestResolver(requestResolver) }
                .redirectionEndpoint { it.baseUri(apiPathProperties.oauth2.loginCallbackBaseUri) }
                .userInfoEndpoint { it.oidcUserService(customOidcUserService) }
                .successHandler(customOAuth2LoginSuccessHandler)
                .failureHandler(customOAuth2LoginFailureHandler)
        }
        .logout { logout ->
            logout
                .logoutUrl(apiPathProperties.auth.logout)
                .addLogoutHandler(clearSiteDataLogoutHandler())
                .logoutSuccessHandler(customLogoutSuccessHandler)
        }
        .build()

    private fun clearSiteDataLogoutHandler(): LogoutHandler =
        HeaderWriterLogoutHandler(ClearSiteDataHeaderWriter(ClearSiteDataHeaderWriter.Directive.STORAGE))
}
