package org.example.market.client

import org.example.grpc.market.GrpcGetEnabledMarketsResponse
import java.util.concurrent.CompletableFuture

interface MarketClient {
    fun getEnabledMarkets(): CompletableFuture<GrpcGetEnabledMarketsResponse>
}
