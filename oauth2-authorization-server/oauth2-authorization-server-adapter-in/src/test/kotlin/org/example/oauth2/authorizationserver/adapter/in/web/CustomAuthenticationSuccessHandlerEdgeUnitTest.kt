package org.example.oauth2.authorizationserver.adapter.`in`.web

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.oauth2.authorizationserver.token.application.policy.RefreshTokenPolicy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.mockito.Mockito.mock
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.oauth2.core.AuthorizationGrantType
import org.springframework.security.oauth2.core.OAuth2AccessToken
import org.springframework.security.oauth2.core.OAuth2RefreshToken
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient
import java.util.Base64

class CustomAuthenticationSuccessHandlerEdgeUnitTest {

    private val authorizationService = mock(OAuth2AuthorizationService::class.java)
    private val refreshTokenPolicy = mock(RefreshTokenPolicy::class.java)
    private val client = RegisteredClient.withId("client")
        .clientId("client")
        .authorizationGrantType(AuthorizationGrantType.TOKEN_EXCHANGE)
        .build()
    private val user = UsernamePasswordAuthenticationToken("user", null)
    private val response = MockHttpServletResponse()
    private val sut = CustomAuthenticationSuccessHandler(
        OAuth2AccessTokenResponseHttpMessageConverter(),
        authorizationService,
        refreshTokenPolicy,
        ObjectMapper(),
    )

    @Test
    @DisplayName("발급 시각이 없어도 토큰을 JSON으로 응답하고 sub로 저장한다")
    fun writesJson() {
        val token = jwt("""{"sub":"user","exp":1,"nick":null}""")

        handle(token)

        val body = ObjectMapper().readTree(response.contentAsString)
        assertThat(body["access_token"].asText()).isEqualTo(token)
        assertThat(body["refresh_token"].asText()).isEqualTo("rt")
        assertThat(body["token_type"].asText()).isEqualTo("Bearer")
        assertThat(savedPrincipalName()).isEqualTo("user")
    }

    @Test
    @DisplayName("sub가 JSON null이면 문자열 null로 저장한다")
    fun nullSub() {
        handle(jwt("""{"sub":null}"""))

        assertThat(savedPrincipalName()).isEqualTo("null")
    }

    @Test
    @DisplayName("sub가 공백이면 예외를 던진다")
    fun blankSub() {
        assertThatThrownBy { handle(jwt("""{"sub":" "}""")) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("JWT claim 'sub' is missing")
    }

    @Test
    @DisplayName("서명 부분이 비었거나 조각 수가 다르면 JWT로 보지 않는다")
    fun invalidJwt() {
        val unsigned = jwt("""{"sub":"user"}""").removeSuffix("signature")

        listOf(unsigned, "a.b", "a.b.c.d", "..").forEach { token ->
            assertThatThrownBy { handle(token) }
                .isInstanceOf(IllegalArgumentException::class.java)
                .hasMessage("Invalid JWT format")
        }
    }

    @Test
    @DisplayName("사용자 정보 타입이 다르면 예외를 던진다")
    fun unsupportedPrincipal() {
        val accessToken = accessToken("token")
        val authentication = mock(OAuth2AccessTokenAuthenticationToken::class.java)
        given(authentication.principal).willReturn("user")
        given(authentication.accessToken).willReturn(accessToken)
        given(authentication.registeredClient).willReturn(client)

        assertThatThrownBy { sut.onAuthenticationSuccess(MockHttpServletRequest(), response, authentication) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("Unsupported principal type: java.lang.String")
    }

    private fun handle(token: String) {
        val authentication = OAuth2AccessTokenAuthenticationToken(client, user, accessToken(token))
        given(refreshTokenPolicy.resolve(null, authentication, user, client))
            .willReturn(OAuth2RefreshToken("rt", null))
        given(refreshTokenPolicy.shouldSave(null, authentication)).willReturn(true)

        sut.onAuthenticationSuccess(MockHttpServletRequest(), response, authentication)
    }

    private fun savedPrincipalName(): String {
        val captor = ArgumentCaptor.forClass(OAuth2Authorization::class.java)
        then(authorizationService).should().save(captor.capture())
        return captor.value.principalName
    }

    private fun accessToken(token: String) = OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, token, null, null)

    private fun jwt(payload: String): String =
        "header.${Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())}.signature"
}
