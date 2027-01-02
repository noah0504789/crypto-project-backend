package org.example.chat.chatroom.adapter.`in`.stream

import org.example.chat.chatroom.application.port.`in`.ChatRoomDlqHandler
import org.example.chat.chatroom.application.port.`in`.ChatRoomEventHandler
import org.example.common.dlq.application.port.`in`.DlqRecordUseCase
import org.example.common.enums.KafkaHeaderKey
import org.example.common.event.HandleableEvent
import org.example.common.event.RecoverableEvent
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.messaging.Message
import java.util.function.Consumer

@Configuration
class KafkaChatRoomBinder {

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun chatRoomEventConsumer(
        handler: ChatRoomEventHandler,
    ): Consumer<Message<HandleableEvent<ChatRoomEventHandler>>> = Consumer { message ->
        message.payload.handle(handler, message.headerText(KafkaHeaderKey.TRANSACTION_ID))
    }

    @Bean
    fun chatRoomDlqEventConsumer(
        handler: ChatRoomDlqHandler,
        dlqRecord: DlqRecordUseCase,
    ): Consumer<Message<RecoverableEvent<ChatRoomDlqHandler>>> = Consumer { message ->
        val dlqId = message.headerText(KafkaHeaderKey.DLQ_ID)
        val txId = message.headerText(KafkaHeaderKey.TRANSACTION_ID)

        try {
            message.payload.handle(handler)
        } catch (e: RuntimeException) {
            dlqRecord.fail(dlqId, e.message)
            log.error("[dlq] handling failed. dlqId={}, txId={}", dlqId, txId, e)
            return@Consumer
        }

        dlqRecord.complete(dlqId)
        log.debug("[dlq] mark completed. dlqId={}, txId={}", dlqId, txId)
    }

    private fun Message<*>.headerText(key: KafkaHeaderKey): String = "${headers[key.value()]}"
}
