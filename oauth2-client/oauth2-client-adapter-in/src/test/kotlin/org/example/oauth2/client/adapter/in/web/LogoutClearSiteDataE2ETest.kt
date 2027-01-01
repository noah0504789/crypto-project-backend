package org.example.oauth2.client.adapter.`in`.web

import config.TestLogoutExternalDependencyConfig
import config.TestLogoutSecurityDependencyConfig
import config.TestPropertiesConfig
import org.example.common.config.MessageConverterConfig
import org.example.common.test.config.TestBootApplication
import org.example.oauth2.client.adapter.`in`.config.SecurityFilterChainConfig
import org.example.oauth2.client.token.application.service.RefreshTokenService
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@SpringBootTest(
    classes = [
        TestBootApplication::class,
        CustomLogoutSuccessHandler::class,
        RefreshTokenService::class,
        RefreshTokenCookies::class,
        SecurityFilterChainConfig::class,
        MessageConverterConfig::class,
        TestPropertiesConfig::class,
        TestLogoutSecurityDependencyConfig::class,
        TestLogoutExternalDependencyConfig::class,
    ],
)
@AutoConfigureMockMvc
class LogoutClearSiteDataE2ETest(@Autowired private val mockMvc: MockMvc) {

    @Test
    @DisplayName("로그아웃 응답은 브라우저 저장소를 비우게 하고 서버 세션을 만들지 않는다")
    fun clearsBrowserStorage() {
        mockMvc.perform(post("/auth/logout").secure(true))
            .andExpect(status().isUnauthorized)
            .andExpect(header().string("Clear-Site-Data", "\"storage\""))
            .andExpect(request().sessionAttributeDoesNotExist())
    }
}
