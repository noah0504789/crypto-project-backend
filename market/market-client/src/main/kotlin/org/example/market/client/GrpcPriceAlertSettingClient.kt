package org.example.market.client

import io.grpc.Channel
import net.devh.boot.grpc.client.inject.GrpcClient
import org.example.common.grpc.client.GrpcFutures
import org.example.grpc.market.GrpcFindPriceAlertReceiversRequest
import org.example.grpc.market.GrpcFindPriceAlertReceiversResponse
import org.example.grpc.market.PriceAlertSettingServiceGrpc
import org.example.market.client.properties.GrpcMarketClientProperties
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@Service
class GrpcPriceAlertSettingClient(
    private val grpcMarketClientProperties: GrpcMarketClientProperties,
) : PriceAlertSettingClient {

    @GrpcClient("market-client")
    private lateinit var channel: Channel

    override fun findReceiverIds(
        marketCode: String?,
        targetChangeRate: BigDecimal?,
    ): CompletableFuture<GrpcFindPriceAlertReceiversResponse> {
        if (marketCode.isNullOrBlank() || targetChangeRate == null) {
            return CompletableFuture.completedFuture(GrpcFindPriceAlertReceiversResponse.getDefaultInstance())
        }

        val request = GrpcFindPriceAlertReceiversRequest.newBuilder()
            .setMarketCode(marketCode)
            .setTargetChangeRate(targetChangeRate.toPlainString())
            .build()

        return GrpcFutures.toCompletableFuture(stub().findReceiverIds(request))
    }

    private fun stub(): PriceAlertSettingServiceGrpc.PriceAlertSettingServiceFutureStub =
        PriceAlertSettingServiceGrpc.newFutureStub(channel)
            .withDeadlineAfter(grpcMarketClientProperties.deadlineMillis(), TimeUnit.MILLISECONDS)
}
