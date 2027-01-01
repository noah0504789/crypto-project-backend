package org.example.oauth2.authorizationserver.adapter.`in`.config

import org.assertj.core.api.Assertions.assertThat
import org.example.common.properties.JwtProperties
import org.example.oauth2.authorizationserver.authorization.application.OAuth2RegisteredClientProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.ClientAuthenticationMethod
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat
import java.time.Duration

class AuthorizationServerConfigUnitTest {

    private val passwordEncoder = PasswordEncoderConfig().passwordEncoder()
    private val sut = AuthorizationServerConfig(
        JwtProperties("key", 1, "http://issuer", "jwks", "sign", 7_200_000L, 604_800_000L, 1, 1),
        OAuth2RegisteredClientProperties("client", "registration", "test-secret"),
        passwordEncoder,
    )

    @Test
    @DisplayName("등록 client의 발급 방식, 만료 시간, 토큰 설정을 유지한다")
    fun registeredClient() {
        val client = sut.registeredClientRepository().findByClientId("client")!!

        assertThat(client.id).isEqualTo("client")
        assertThat(client.clientAuthenticationMethods)
            .containsExactly(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
        assertThat(client.authorizationGrantTypes)
            .containsExactlyInAnyOrder(AuthorizationGrantType.TOKEN_EXCHANGE, AuthorizationGrantType.REFRESH_TOKEN)
        assertThat(client.clientSettings.isRequireAuthorizationConsent).isFalse()
        assertThat(client.tokenSettings.accessTokenTimeToLive).isEqualTo(Duration.ofHours(2))
        assertThat(client.tokenSettings.refreshTokenTimeToLive).isEqualTo(Duration.ofDays(7))
        assertThat(client.tokenSettings.accessTokenFormat).isEqualTo(OAuth2TokenFormat.SELF_CONTAINED)
        assertThat(client.tokenSettings.isReuseRefreshTokens).isFalse()
    }

    @Test
    @DisplayName("client secret은 bcrypt 해시로 저장하고 issuer는 설정을 따른다")
    fun secretAndIssuer() {
        val secret = sut.registeredClientRepository().findByClientId("client")!!.clientSecret

        assertThat(secret).startsWith("{bcrypt}")
        assertThat(passwordEncoder.matches("test-secret", secret)).isTrue()
        assertThat(sut.authorizationServerSettings().issuer).isEqualTo("http://issuer")
    }
}
