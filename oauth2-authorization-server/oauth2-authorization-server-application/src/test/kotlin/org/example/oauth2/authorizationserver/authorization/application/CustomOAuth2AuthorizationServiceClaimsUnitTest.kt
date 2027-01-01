package org.example.oauth2.authorizationserver.authorization.application

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.oauth2.authorizationserver.token.application.port.out.AccessTokenPort
import org.example.oauth2.authorizationserver.token.application.port.out.RefreshTokenPort
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient
import java.security.Principal
import java.time.Instant

class CustomOAuth2AuthorizationServiceClaimsUnitTest {

    private val accessTokenPort = mock(AccessTokenPort::class.java)
    private val refreshTokenPort = mock(RefreshTokenPort::class.java)
    private val client = RegisteredClient.withId("client")
        .clientId("client")
        .authorizationGrantType(AuthorizationGrantType.TOKEN_EXCHANGE)
        .build()
    private val sut = CustomOAuth2AuthorizationService(
        accessTokenPort,
        refreshTokenPort,
        InMemoryRegisteredClientRepository(client),
        OAuth2RegisteredClientProperties("client", "registration", "test-secret"),
    )

    @Test
    @DisplayName("email이 비어 있으면 sub를 사용자 이름으로 쓰고 ISO 형식 시각도 읽는다")
    fun fallsBackToSub() {
        val result = find(mapOf("email" to " ", "sub" to "sub-1", "iat" to "2026-05-14T04:00:00Z", "exp" to ""))!!

        assertThat(result.principalName).isEqualTo("sub-1")
        assertThat(result.getAttribute<Any>(Principal::class.java.name))
            .isEqualTo(UsernamePasswordAuthenticationToken("sub-1", null))
        assertThat(result.accessToken.token.issuedAt).isEqualTo(Instant.parse("2026-05-14T04:00:00Z"))
        assertThat(result.accessToken.token.expiresAt).isNull()
    }

    @Test
    @DisplayName("email과 sub가 모두 없으면 예외를 던진다")
    fun missingPrincipal() {
        assertThatThrownBy { find(mapOf("iat" to "1")) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("JWT claims must contain email or sub")
    }

    @Test
    @DisplayName("토큰이 null이면 예외를 던지고, 토큰 종류가 없거나 다르면 null을 돌려준다")
    fun tokenAndType() {
        assertThatThrownBy { sut.findByToken(null, OAuth2TokenType.ACCESS_TOKEN) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("token cannot be empty")
        assertThat(sut.findByToken("token", null)).isNull()
        assertThat(sut.findByToken("token", OAuth2TokenType("code"))).isNull()
    }

    private fun find(claims: Map<String, String>): OAuth2Authorization? {
        given(accessTokenPort.existsByToken("token")).willReturn(true)
        given(accessTokenPort.findClaims("token")).willReturn(claims)
        return sut.findByToken("token", OAuth2TokenType.ACCESS_TOKEN)
    }
}
