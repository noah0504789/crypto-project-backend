package org.example.oauth2.client.adapter.`in`.web

import org.assertj.core.api.Assertions.assertThat
import org.example.common.properties.FrontendProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.BadCredentialsException

class CustomOAuth2LoginFailureHandlerUnitTest {

    @Test
    @DisplayName("로그인이 실패하면 오류 내용은 숨기고 실패 화면으로 보낸다")
    fun redirectsToFailurePage() {
        val frontend = FrontendProperties("http://localhost:5500", FrontendProperties.OAuth2("/ok.html", "/fail.html"))
        val response = MockHttpServletResponse()

        CustomOAuth2LoginFailureHandler(frontend)
            .onAuthenticationFailure(MockHttpServletRequest(), response, BadCredentialsException("secret detail"))

        assertThat(response.redirectedUrl).isEqualTo("http://localhost:5500/fail.html?error=oauth2_login_failed")
    }
}
