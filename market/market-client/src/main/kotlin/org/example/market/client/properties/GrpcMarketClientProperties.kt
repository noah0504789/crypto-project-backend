package org.example.market.client.properties

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/** market.v1 gRPC 호출 deadline(Market·PriceAlertSetting 공용). */
@ConfigurationProperties(prefix = "app.grpc.market-client")
data class GrpcMarketClientProperties(val deadline: Duration) {

    fun deadlineMillis(): Long = deadline.toMillis()
}
