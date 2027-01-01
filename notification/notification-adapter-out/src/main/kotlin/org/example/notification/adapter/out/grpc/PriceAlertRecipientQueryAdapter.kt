package org.example.notification.adapter.out.grpc

import org.example.common.enums.PriceAlertChangeRateThreshold
import org.example.common.grpc.client.GrpcFutures
import org.example.market.client.PriceAlertSettingClient
import org.example.notification.application.port.out.PriceAlertRecipientQueryPort
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class PriceAlertRecipientQueryAdapter(
    private val priceAlertSettingClient: PriceAlertSettingClient,
) : PriceAlertRecipientQueryPort {

    override fun findReceiverIds(marketCode: String, threshold: String): List<UUID> {
        if (marketCode.isBlank() || threshold.isBlank()) return emptyList()

        val targetChangeRate = PriceAlertChangeRateThreshold.toBigDecimal(threshold)

        return GrpcFutures.join(priceAlertSettingClient.findReceiverIds(marketCode, targetChangeRate))
            .receiverIdsList
            .map { UUID.fromString(it) }
    }
}
