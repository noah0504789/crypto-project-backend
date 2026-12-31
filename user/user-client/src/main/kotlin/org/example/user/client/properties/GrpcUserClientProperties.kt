package org.example.user.client.properties

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/** user.v1 gRPC 호출 deadline. */
@ConfigurationProperties(prefix = "app.grpc.user-client")
data class GrpcUserClientProperties(val deadline: Duration) {

    fun deadlineMillis(): Long = deadline.toMillis()
}
