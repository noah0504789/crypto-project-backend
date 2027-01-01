package org.example.chat.chatmessage.adapter.`in`.stream

import org.example.chat.chatmessage.application.event.ChatMessagePersistEvent
import org.example.chat.chatmessage.application.port.`in`.ChatMessageCacheRefillHandler
import org.example.chat.chatmessage.application.port.`in`.ChatMessageDlqHandler
import org.example.chat.chatmessage.application.port.`in`.ChatMessageEventHandler
import org.example.chat.chatmessage.application.port.out.ChatMessageMetricsPort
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
class KafkaChatMessageBinder {

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun chatMessageEventConsumer(
        handler: ChatMessageEventHandler,
        metrics: ChatMessageMetricsPort,
    ): Consumer<Message<List<HandleableEvent<ChatMessageEventHandler>>>> = Consumer { message ->
        metrics.recordHandler {
            if (message.payload.isNotEmpty()) {
                handler.handleBatch(
                    message.payload.map { it as ChatMessagePersistEvent },
                    message.headerText(KafkaHeaderKey.TRANSACTION_ID),
                )
            }
        }
    }

    @Bean
    fun chatMessageCacheEventConsumer(
        handler: ChatMessageCacheRefillHandler,
    ): Consumer<Message<HandleableEvent<ChatMessageCacheRefillHandler>>> = Consumer { message ->
        message.payload.handle(handler, message.headerText(KafkaHeaderKey.TRANSACTION_ID))
    }

    @Bean
    fun chatMessageDlqEventConsumer(
        handler: ChatMessageDlqHandler,
        dlqRecord: DlqRecordUseCase,
    ): Consumer<Message<RecoverableEvent<ChatMessageDlqHandler>>> = Consumer { message ->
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
