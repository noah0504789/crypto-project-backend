package org.example.market.catalog.adapter.`in`.grpc

import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.example.grpc.market.GrpcGetEnabledMarketsRequest
import org.example.grpc.market.GrpcGetEnabledMarketsResponse
import org.example.grpc.market.GrpcMarket
import org.example.market.catalog.application.port.`in`.MarketQueryUseCase
import org.example.market.catalog.domain.model.Market
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.BDDMockito.given
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock

class GrpcMarketServiceUnitTest {

    @Test
    @DisplayName("활성 마켓의 모든 필드를 순서대로 응답에 담는다")
    fun returnsEnabledMarkets() {
        val queries = mock(MarketQueryUseCase::class.java)
        given(queries.getMarkets()).willReturn(
            listOf(
                Market.rehydrate(1L, "KRW-BTC", "BTC", "비트코인", "Bitcoin", true, null, null),
                Market.rehydrate(2L, "KRW-ETH", "ETH", "이더리움", "Ethereum", true, null, null),
            ),
        )
        @Suppress("UNCHECKED_CAST")
        val observer = mock(StreamObserver::class.java) as StreamObserver<GrpcGetEnabledMarketsResponse>

        GrpcMarketService(queries).getEnabledMarkets(GrpcGetEnabledMarketsRequest.getDefaultInstance(), observer)

        val response = ArgumentCaptor.forClass(GrpcGetEnabledMarketsResponse::class.java)
        val order = inOrder(observer)
        order.verify(observer).onNext(response.capture())
        order.verify(observer).onCompleted()
        assertThat(response.value.marketsList).containsExactly(
            grpcMarket(1L, "KRW-BTC", "BTC", "비트코인", "Bitcoin"),
            grpcMarket(2L, "KRW-ETH", "ETH", "이더리움", "Ethereum"),
        )
    }

    private fun grpcMarket(id: Long, code: String, symbol: String, koreanName: String, englishName: String): GrpcMarket =
        GrpcMarket.newBuilder()
            .setId(id)
            .setMarketCode(code)
            .setSymbol(symbol)
            .setKoreanName(koreanName)
            .setEnglishName(englishName)
            .build()
}
