package org.example.oauth2.client.adapter.`in`.config

import org.example.common.properties.ApiPathProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest
import org.springframework.security.oauth2.client.endpoint.RestClientRefreshTokenTokenResponseClient
import org.springframework.security.oauth2.client.endpoint.RestClientTokenExchangeTokenResponseClient
import org.springframework.security.oauth2.client.endpoint.TokenExchangeGrantRequest
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver

@Configuration
class OAuth2Config {

    @Bean
    fun oauth2AuthorizationRequestResolver(
        clientRegistrationRepository: ClientRegistrationRepository,
        apiPathProperties: ApiPathProperties,
    ): OAuth2AuthorizationRequestResolver = DefaultOAuth2AuthorizationRequestResolver(
        clientRegistrationRepository,
        apiPathProperties.oauth2.authorizationBaseUri,
    ).apply {
        setAuthorizationRequestCustomizer { customizer ->
            customizer.attributes { attributes ->
                if (attributes["registration_id"] == "google") {
                    customizer.additionalParameters { parameters ->
                        parameters["access_type"] = "offline"
                        parameters["prompt"] = "consent"
                    }
                }
            }
        }
    }

    @Bean
    fun oidcUserService(): OidcUserService = OidcUserService()

    @Bean
    fun refreshTokenResponseClient(): OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> =
        RestClientRefreshTokenTokenResponseClient()

    @Bean
    fun tokenExchangeResponseClient(): OAuth2AccessTokenResponseClient<TokenExchangeGrantRequest> =
        RestClientTokenExchangeTokenResponseClient()
}
