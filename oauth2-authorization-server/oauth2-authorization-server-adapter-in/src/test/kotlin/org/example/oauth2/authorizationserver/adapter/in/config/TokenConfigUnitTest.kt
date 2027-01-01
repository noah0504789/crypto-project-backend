package org.example.oauth2.authorizationserver.adapter.`in`.config

import org.assertj.core.api.Assertions.assertThat
import org.example.oauth2.authorizationserver.user.application.port.`in`.UserQueryUseCase
import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.mockito.Mockito.mock
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext
import java.util.Optional

class TokenConfigUnitTest {

    private val userQueryUseCase = mock(UserQueryUseCase::class.java)
    private val sut = TokenConfig().jwtCustomizer(userQueryUseCase)

    @Test
    @DisplayName("access token에만 회원 ID와 권한을 넣는다")
    fun accessToken() {
        given(userQueryUseCase.findByEmail(EMAIL))
            .willReturn(Optional.of(UserAuthorityResult("user-id", listOf("ROLE_USER"))))

        assertThat(customize(OAuth2TokenType.ACCESS_TOKEN, UsernamePasswordAuthenticationToken(EMAIL, null)))
            .isEqualTo(mapOf("iss" to "test", "roles" to listOf("ROLE_USER"), "id" to "user-id"))
    }

    @Test
    @DisplayName("다른 토큰이거나 사용자 이름이 없으면 회원을 조회하지 않는다")
    fun skip() {
        val principal = UsernamePasswordAuthenticationToken(EMAIL, null)
        val nameless = mock(Authentication::class.java)

        assertThat(customize(OAuth2TokenType.REFRESH_TOKEN, principal)).containsOnlyKeys("iss")
        assertThat(customize(OAuth2TokenType.ACCESS_TOKEN, null)).containsOnlyKeys("iss")
        assertThat(customize(OAuth2TokenType.ACCESS_TOKEN, nameless)).containsOnlyKeys("iss")
        then(userQueryUseCase).shouldHaveNoInteractions()
    }

    private fun customize(type: OAuth2TokenType, principal: Authentication?): Map<String, Any> {
        val claims = JwtClaimsSet.builder().claim("iss", "test")
        val builder = JwtEncodingContext.with(JwsHeader.with(SignatureAlgorithm.RS256), claims).tokenType(type)
        principal?.let { builder.principal(it) }

        sut.customize(builder.build())
        return claims.build().claims
    }

    private companion object {
        const val EMAIL = "user@test.com"
    }
}
