package org.example.oauth2.client.adapter.`in`.authorizedclient

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService

class CustomOAuth2AuthorizedClientRepositoryUnitTest {

    private val service = mock(OAuth2AuthorizedClientService::class.java)
    private val repository = CustomOAuth2AuthorizedClientRepository(service)
    private val principal = TestingAuthenticationToken("user@test.com", null)
    private val client = mock(OAuth2AuthorizedClient::class.java)
    private val request = MockHttpServletRequest()
    private val response = MockHttpServletResponse()

    @Test
    @DisplayName("저장, 조회, 삭제를 모두 로그인 이름 기준으로 맡긴다")
    fun delegatesByPrincipalName() {
        given(service.loadAuthorizedClient<OAuth2AuthorizedClient>("google", "user@test.com")).willReturn(client)

        repository.saveAuthorizedClient(client, principal, request, response)
        val loaded = repository.loadAuthorizedClient<OAuth2AuthorizedClient>("google", principal, request)
        repository.removeAuthorizedClient("google", principal, request, response)

        assertThat(loaded).isSameAs(client)
        verify(service).saveAuthorizedClient(client, principal)
        verify(service).removeAuthorizedClient("google", "user@test.com")
    }

    @Test
    @DisplayName("저장된 로그인 정보가 없으면 null 이다")
    fun returnsNullWhenMissing() {
        assertThat(repository.loadAuthorizedClient<OAuth2AuthorizedClient>("google", principal, request)).isNull()
    }
}
