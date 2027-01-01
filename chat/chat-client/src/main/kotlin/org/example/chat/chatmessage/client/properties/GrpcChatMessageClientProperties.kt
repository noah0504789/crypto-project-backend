package org.example.chat.chatmessage.client.properties

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/** chatmessage.v1 gRPC 호출 deadline. */
@ConfigurationProperties(prefix = "app.grpc.chat-client")
data class GrpcChatMessageClientProperties(val deadline: Duration) {

    fun deadlineMillis(): Long = deadline.toMillis()
}
