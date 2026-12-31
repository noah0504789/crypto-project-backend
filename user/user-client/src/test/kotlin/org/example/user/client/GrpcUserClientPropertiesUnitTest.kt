package org.example.user.client

import org.assertj.core.api.Assertions.assertThat
import org.example.user.client.properties.GrpcUserClientProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class GrpcUserClientPropertiesUnitTest {

    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)

    @Test
    @DisplayName("deadline 을 읽어 밀리초로 바꾼다")
    fun bindsDeadline() {
        runner.withPropertyValues("app.grpc.user-client.deadline=3500ms").run { context ->
            assertThat(context.getBean(GrpcUserClientProperties::class.java).deadlineMillis()).isEqualTo(3500)
        }
    }

    @Test
    @DisplayName("deadline 이 없으면 기동하지 않는다")
    fun rejectsMissingDeadline() {
        runner.run { context -> assertThat(context).hasFailed() }
    }

    @EnableConfigurationProperties(GrpcUserClientProperties::class)
    class PropertiesConfig
}
