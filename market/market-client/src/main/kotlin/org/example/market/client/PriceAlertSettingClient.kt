package org.example.market.client

import org.example.grpc.market.GrpcFindPriceAlertReceiversResponse
import java.math.BigDecimal
import java.util.concurrent.CompletableFuture

interface PriceAlertSettingClient {
    fun findReceiverIds(
        marketCode: String?,
        targetChangeRate: BigDecimal?,
    ): CompletableFuture<GrpcFindPriceAlertReceiversResponse>
}
