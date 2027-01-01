package org.example.notification.infra.properties

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class NotificationPropertiesUnitTest {

    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)

    @Test
    @DisplayName("캐시 유지 시간은 초 단위 문자열로, 저장 묶음 크기는 숫자로 읽는다")
    fun binds() {
        runner.withPropertyValues("notification.cache.ttl=7d", "notification.persistence.batch-size=1000").run { context ->
            assertThat(context.getBean(NotificationCacheProperties::class.java).ttlSeconds()).isEqualTo("604800")
            assertThat(context.getBean(NotificationPersistenceProperties::class.java))
                .isEqualTo(NotificationPersistenceProperties(1000))
        }
    }

    @Test
    @DisplayName("캐시 유지 시간이 없거나 묶음 크기가 0 이면 기동하지 않는다")
    fun rejectsInvalid() {
        runner.withPropertyValues("notification.persistence.batch-size=1000").run { context -> assertThat(context).hasFailed() }
        runner.withPropertyValues("notification.cache.ttl=7d", "notification.persistence.batch-size=0")
            .run { context -> assertThat(context).hasFailed() }
    }

    @EnableConfigurationProperties(NotificationCacheProperties::class, NotificationPersistenceProperties::class)
    class PropertiesConfig
}
