package org.example.notification.adapter.out.grpc

import org.assertj.core.api.Assertions.assertThat
import org.example.grpc.market.GrpcFindPriceAlertReceiversResponse
import org.example.market.client.PriceAlertSettingClient
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.CompletableFuture

class PriceAlertRecipientQueryAdapterUnitTest {

    private val client = mock(PriceAlertSettingClient::class.java)
    private val adapter = PriceAlertRecipientQueryAdapter(client)

    @Test
    @DisplayName("임계값 이름을 소수 넷째 자리 변화율로 바꿔 수신자를 찾는다")
    fun findsReceivers() {
        val receivers = listOf(UUID(0, 1), UUID(0, 2))
        val response = GrpcFindPriceAlertReceiversResponse.newBuilder().addAllReceiverIds(receivers.map(UUID::toString)).build()
        given(client.findReceiverIds("KRW-BTC", BigDecimal("0.0300"))).willReturn(CompletableFuture.completedFuture(response))

        assertThat(adapter.findReceiverIds("KRW-BTC", "PERCENT_3")).isEqualTo(receivers)
    }

    @Test
    @DisplayName("종목 코드나 임계값이 비면 market 을 부르지 않는다")
    fun skipsBlankInput() {
        assertThat(adapter.findReceiverIds(" ", "PERCENT_3")).isEmpty()
        assertThat(adapter.findReceiverIds("KRW-BTC", "")).isEmpty()
        verifyNoInteractions(client)
    }
}
