package org.example.oauth2.client.adapter.`in`.config

import org.assertj.core.api.Assertions.assertThat
import org.example.common.properties.ApiPathProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.security.oauth2.client.registration.ClientRegistration
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository
import org.springframework.security.oauth2.core.AuthorizationGrantType

class OAuth2ConfigUnitTest {

    private val resolver = OAuth2Config().oauth2AuthorizationRequestResolver(
        InMemoryClientRegistrationRepository(registration("google"), registration("kakao")),
        ApiPathProperties(
            null,
            null,
            null,
            ApiPathProperties.OAuth2("/oauth2/authorization", null, null, null, null, null),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
        ),
    )

    @Test
    @DisplayName("Google 로그인 요청에는 refresh token 을 받기 위한 값을 붙인다")
    fun addsOfflineAccessForGoogle() {
        assertThat(additionalParameters("google"))
            .containsEntry("access_type", "offline")
            .containsEntry("prompt", "consent")
    }

    @Test
    @DisplayName("Kakao 로그인 요청에는 Google 전용 값을 붙이지 않는다")
    fun keepsKakaoRequest() {
        assertThat(additionalParameters("kakao")).doesNotContainKeys("access_type", "prompt")
    }

    private fun additionalParameters(provider: String): Map<String, Any> {
        val request = MockHttpServletRequest("GET", "/oauth2/authorization/$provider")
        request.servletPath = "/oauth2/authorization/$provider"

        return resolver.resolve(request)!!.additionalParameters
    }

    private fun registration(id: String): ClientRegistration = ClientRegistration.withRegistrationId(id)
        .clientId("$id-client")
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
        .scope("openid")
        .authorizationUri("https://$id.test/authorize")
        .tokenUri("https://$id.test/token")
        .build()
}
