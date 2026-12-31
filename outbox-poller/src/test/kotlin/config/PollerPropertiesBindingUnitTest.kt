package config

import org.assertj.core.api.Assertions.assertThat
import org.example.outboxpoller.dlq.DlqPollerProperties
import org.example.outboxpoller.outbox.MongoOutboxPollerProperties
import org.example.outboxpoller.outbox.OutboxPollerProperties
import org.example.outboxpoller.outbox.failed.FailedOutboxPollerProperties
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class PollerPropertiesBindingUnitTest {

    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
        .withUserConfiguration(PropertiesConfig::class.java)
        .withPropertyValues(*VALID)

    @Test
    @DisplayName("설정이 모두 있으면 기동하고, 생략한 enabled 는 꺼짐, 생략한 MongoDB 목록은 빈 목록이 된다")
    fun bindsValidProperties() {
        runner.run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).getBean(DlqPollerProperties::class.java).hasFieldOrPropertyWithValue("enabled", false)
            assertThat(context).getBean(DlqPollerProperties::class.java).hasFieldOrPropertyWithValue("batchSize", 7)
            assertThat(context).getBean(FailedOutboxPollerProperties::class.java).hasFieldOrPropertyWithValue("enabled", false)
            assertThat(context).getBean(MongoOutboxPollerProperties::class.java)
                .hasFieldOrPropertyWithValue("databases", emptyMap<String, String>())
        }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "poller.outbox.general.batch-size=0",
            "poller.outbox.general.fixed-delay-ms=-1",
            "poller.outbox.broadcast.max-retry-cnt=0",
            "poller.outbox.broadcast.retry-delay-ms=0",
            "poller.outbox-failed.fixed-delay-ms=0",
            "poller.outbox-failed.batch-size=-5",
        ],
    )
    @DisplayName("양수여야 하는 값이 0 이하이면 기동하지 않는다")
    fun rejectsNonPositiveValues(property: String) {
        runner.withPropertyValues(property).run { context -> assertThat(context).hasFailed() }
    }

    @ParameterizedTest
    @ValueSource(strings = ["poller.outbox.general.enabled", "poller.outbox.broadcast.retry-delay-ms", "poller.outbox-failed.batch-size"])
    @DisplayName("필수 값이 빠지면 기동하지 않는다")
    fun rejectsMissingValues(missing: String) {
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration::class.java))
            .withUserConfiguration(PropertiesConfig::class.java)
            .withPropertyValues(*VALID.filterNot { it.startsWith("$missing=") }.toTypedArray())
            .run { context -> assertThat(context).hasFailed() }
    }

    @EnableConfigurationProperties(
        OutboxPollerProperties::class,
        DlqPollerProperties::class,
        FailedOutboxPollerProperties::class,
        MongoOutboxPollerProperties::class,
    )
    class PropertiesConfig

    private companion object {
        val VALID = arrayOf(
            "poller.outbox.general.enabled=true",
            "poller.outbox.general.fixed-delay-ms=5000",
            "poller.outbox.general.batch-size=100",
            "poller.outbox.general.max-retry-cnt=3",
            "poller.outbox.general.retry-delay-ms=30000",
            "poller.outbox.broadcast.enabled=true",
            "poller.outbox.broadcast.fixed-delay-ms=300",
            "poller.outbox.broadcast.batch-size=100",
            "poller.outbox.broadcast.max-retry-cnt=3",
            "poller.outbox.broadcast.retry-delay-ms=30000",
            "poller.dlq.fixed-delay-ms=10000",
            "poller.dlq.batch-size=7",
            "poller.outbox-failed.fixed-delay-ms=10000",
            "poller.outbox-failed.batch-size=100",
        )
    }
}
