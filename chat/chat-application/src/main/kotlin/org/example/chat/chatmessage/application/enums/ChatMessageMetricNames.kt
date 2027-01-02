package org.example.chat.chatmessage.application.enums

object ChatMessageMetricNames {

    const val HANDLER_DURATION = "chat.message.persistence.handler"
    const val STAGE_DURATION = "chat.message.persistence.stage"
    const val BATCH_MESSAGES = "chat.message.persistence.batch.messages"
    const val BATCH_ROOMS = "chat.message.persistence.batch.rooms"
    const val MESSAGES = "chat.message.persistence.messages"
    const val RETRY_FAILURES = "chat.message.persistence.retry.failures"
    const val DLQ_TRANSITIONS = "chat.message.persistence.dlq.transitions"
}
