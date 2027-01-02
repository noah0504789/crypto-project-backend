package org.example.chat.chatmessage.adapter.out.metrics

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.DistributionSummary
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.example.chat.chatmessage.application.enums.ChatMessageInsertStage
import org.example.chat.chatmessage.application.enums.ChatMessageMetricNames
import org.example.chat.chatmessage.application.port.out.ChatMessageMetricsPort
import org.example.common.tx.AfterCommitExecutor
import org.springframework.stereotype.Component

@Component
class MicrometerChatMessageMetricsAdapter(private val registry: MeterRegistry) : ChatMessageMetricsPort {

    private val handlerSuccessTimer = handlerTimer("success")
    private val handlerFailureTimer = handlerTimer("failure")
    private val stageTimers = ChatMessageInsertStage.entries.associateWith { stageTimer(it) }
    private val batchMessageSummary = summary(
        ChatMessageMetricNames.BATCH_MESSAGES,
        "messages",
        "Number of chat messages in a committed persistence batch",
    )
    private val batchRoomSummary = summary(
        ChatMessageMetricNames.BATCH_ROOMS,
        "rooms",
        "Number of distinct rooms in a committed persistence batch",
    )
    private val newMessageCounter = messageCounter("new")
    private val duplicateMessageCounter = messageCounter("duplicate")
    private val retryableFailureCounter = Counter.builder(ChatMessageMetricNames.RETRY_FAILURES)
        .description("Retryable chat message persistence attempt failures")
        .register(registry)
    private val dlqPublishedCounter = dlqCounter("published")
    private val dlqPublishFailedCounter = dlqCounter("publish_failed")

    override fun recordHandler(action: Runnable) {
        val sample = Timer.start(registry)
        try {
            action.run()
            sample.stop(handlerSuccessTimer)
        } catch (e: Throwable) {
            sample.stop(handlerFailureTimer)
            throw e
        }
    }

    override fun recordMessageInsert(action: Runnable) {
        recordStage(ChatMessageInsertStage.MESSAGE_INSERT, action)
    }

    override fun recordRoomCounter(action: Runnable) {
        recordStage(ChatMessageInsertStage.ROOM_COUNTER, action)
    }

    override fun recordCommittedBatch(messageCount: Int, roomCount: Int) {
        AfterCommitExecutor.run {
            batchMessageSummary.record(messageCount.toDouble())
            batchRoomSummary.record(roomCount.toDouble())
            newMessageCounter.increment(messageCount.toDouble())
        }
    }

    override fun recordDuplicateMessage() {
        AfterCommitExecutor.run { duplicateMessageCounter.increment() }
    }

    override fun recordRetryableFailure() {
        retryableFailureCounter.increment()
    }

    override fun recordDlqPublished() {
        dlqPublishedCounter.increment()
    }

    override fun recordDlqPublishFailed() {
        dlqPublishFailedCounter.increment()
    }

    private fun handlerTimer(result: String): Timer =
        Timer.builder(ChatMessageMetricNames.HANDLER_DURATION)
            .description("End-to-end chat message persistence consumer duration")
            .tag("result", result)
            .publishPercentileHistogram()
            .register(registry)

    private fun stageTimer(stage: ChatMessageInsertStage): Timer =
        Timer.builder(ChatMessageMetricNames.STAGE_DURATION)
            .description("Chat message Mongo persistence stage duration")
            .tag("stage", stage.stageTagValue)
            .publishPercentileHistogram()
            .register(registry)

    private fun summary(name: String, baseUnit: String, description: String): DistributionSummary =
        DistributionSummary.builder(name)
            .baseUnit(baseUnit)
            .description(description)
            .register(registry)

    private fun messageCounter(result: String): Counter =
        Counter.builder(ChatMessageMetricNames.MESSAGES)
            .description("Committed new and duplicate chat messages")
            .tag("result", result)
            .register(registry)

    private fun dlqCounter(result: String): Counter =
        Counter.builder(ChatMessageMetricNames.DLQ_TRANSITIONS)
            .description("Chat message persistence DLQ publish transitions")
            .tag("result", result)
            .register(registry)

    private fun recordStage(stage: ChatMessageInsertStage, action: Runnable) {
        stageTimers.getValue(stage).record(action)
    }
}
