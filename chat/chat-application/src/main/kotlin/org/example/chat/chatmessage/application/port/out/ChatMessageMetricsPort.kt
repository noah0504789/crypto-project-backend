package org.example.chat.chatmessage.application.port.out

interface ChatMessageMetricsPort {

    fun recordHandler(action: Runnable)

    fun recordMessageInsert(action: Runnable)

    fun recordRoomCounter(action: Runnable)

    fun recordCommittedBatch(messageCount: Int, roomCount: Int)

    fun recordDuplicateMessage()

    fun recordRetryableFailure()

    fun recordDlqPublished()

    fun recordDlqPublishFailed()
}
