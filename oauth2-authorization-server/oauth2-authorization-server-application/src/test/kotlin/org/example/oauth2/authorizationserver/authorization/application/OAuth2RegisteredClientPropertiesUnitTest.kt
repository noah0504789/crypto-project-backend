package org.example.oauth2.authorizationserver.authorization.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class OAuth2RegisteredClientPropertiesUnitTest {

    @Test
    @DisplayName("oauth2.registered-client 설정 값을 그대로 읽는다")
    fun bind() {
        ApplicationContextRunner()
            .withUserConfiguration(Config::class.java)
            .withPropertyValues(
                "oauth2.registered-client.id=client",
                "oauth2.registered-client.registration-id=registration",
                "oauth2.registered-client.secret=test-secret",
            )
            .run { context ->
                assertThat(context.getBean(OAuth2RegisteredClientProperties::class.java))
                    .isEqualTo(OAuth2RegisteredClientProperties("client", "registration", "test-secret"))
            }
    }

    @EnableConfigurationProperties(OAuth2RegisteredClientProperties::class)
    class Config
}
