package org.example.notification.adapter.`in`.stream

import org.assertj.core.api.Assertions.assertThat
import org.example.common.event.HandleableEvent
import org.example.notification.application.port.`in`.NotificationEventHandler
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.springframework.messaging.support.MessageBuilder

class KafkaNotificationBinderContractUnitTest {

    @ParameterizedTest
    @CsvSource(
        "notificationEventConsumer, org.example.common.event.HandleableEvent<$IN.NotificationEventHandler>",
        "notificationDlqEventConsumer, org.example.common.event.RecoverableEvent<$IN.NotificationDlqHandler>",
        "priceAlertDetectedEventConsumer, org.example.marketdetection.contract.event.PriceAlertDetectedEvent",
    )
    @DisplayName("Spring Cloud Stream 이 읽는 소비자 이름과 타입을 유지한다")
    fun keepsConsumerTypes(name: String, payloadType: String) {
        val method = KafkaNotificationBinder::class.java.methods.single { it.name == name }

        assertThat(method.genericReturnType.typeName)
            .isEqualTo("java.util.function.Consumer<org.springframework.messaging.Message<$payloadType>>")
    }

    @Test
    @DisplayName("저장 이벤트는 transaction_id 헤더가 없어도 처리한다")
    fun handlesMissingTransactionId() {
        val handler = mock(NotificationEventHandler::class.java)
        @Suppress("UNCHECKED_CAST")
        val event = mock(HandleableEvent::class.java) as HandleableEvent<NotificationEventHandler>

        KafkaNotificationBinder().notificationEventConsumer(handler).accept(MessageBuilder.withPayload(event).build())

        verify(event).handle(handler, "null")
    }

    private companion object {
        const val IN = "org.example.notification.application.port.in"
    }
}
