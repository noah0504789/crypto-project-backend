package org.example.market.catalog.adapter.`in`.grpc

import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.grpc.market.GrpcGetEnabledMarketsRequest
import org.example.grpc.market.GrpcGetEnabledMarketsResponse
import org.example.grpc.market.GrpcMarket
import org.example.grpc.market.MarketServiceGrpc
import org.example.market.catalog.application.port.`in`.MarketQueryUseCase
import org.example.market.catalog.domain.model.Market

@GrpcService
class GrpcMarketService(private val marketQueryUseCase: MarketQueryUseCase) : MarketServiceGrpc.MarketServiceImplBase() {

    override fun getEnabledMarkets(
        request: GrpcGetEnabledMarketsRequest,
        responseObserver: StreamObserver<GrpcGetEnabledMarketsResponse>,
    ) {
        val response = GrpcGetEnabledMarketsResponse.newBuilder()
            .addAllMarkets(marketQueryUseCase.getMarkets().map { toGrpc(it) })
            .build()

        responseObserver.onNext(response)
        responseObserver.onCompleted()
    }

    private fun toGrpc(market: Market): GrpcMarket = GrpcMarket.newBuilder()
        .setId(market.id)
        .setMarketCode(market.marketCode)
        .setSymbol(market.symbol)
        .setKoreanName(market.koreanName)
        .setEnglishName(market.englishName)
        .build()
}
