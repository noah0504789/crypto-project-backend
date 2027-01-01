package org.example.oauth2.client.properties

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class InternalAuthServerPropertiesUnitTest {

    @Test
    @DisplayName("내부 인증 서버의 등록 이름을 읽는다")
    fun binds() {
        ApplicationContextRunner().withUserConfiguration(PropertiesConfig::class.java)
            .withPropertyValues("oauth2.internal-auth-server.client-registration-id=my-authorization-server")
            .run { context ->
                assertThat(context.getBean(InternalAuthServerProperties::class.java))
                    .isEqualTo(InternalAuthServerProperties("my-authorization-server"))
            }
    }

    @EnableConfigurationProperties(InternalAuthServerProperties::class)
    class PropertiesConfig
}
