package org.example.market.client

import io.grpc.Channel
import net.devh.boot.grpc.client.inject.GrpcClient
import org.example.common.grpc.client.GrpcFutures
import org.example.grpc.market.GrpcGetEnabledMarketsRequest
import org.example.grpc.market.GrpcGetEnabledMarketsResponse
import org.example.grpc.market.MarketServiceGrpc
import org.example.market.client.properties.GrpcMarketClientProperties
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@Service
class GrpcMarketClient(private val grpcMarketClientProperties: GrpcMarketClientProperties) : MarketClient {

    @GrpcClient("market-client")
    private lateinit var channel: Channel

    override fun getEnabledMarkets(): CompletableFuture<GrpcGetEnabledMarketsResponse> {
        val request = GrpcGetEnabledMarketsRequest.newBuilder().build()

        return GrpcFutures.toCompletableFuture(stub().getEnabledMarkets(request))
    }

    private fun stub(): MarketServiceGrpc.MarketServiceFutureStub =
        MarketServiceGrpc.newFutureStub(channel)
            .withDeadlineAfter(grpcMarketClientProperties.deadlineMillis(), TimeUnit.MILLISECONDS)
}
