package org.example.market.alert.adapter.`in`.grpc

import io.grpc.Status
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.example.grpc.market.GrpcFindPriceAlertReceiversRequest
import org.example.grpc.market.GrpcFindPriceAlertReceiversResponse
import org.example.market.alert.application.port.`in`.PriceAlertSettingQueryUseCase
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import java.math.BigDecimal
import java.util.UUID

class GrpcPriceAlertSettingServiceUnitTest {

    private val queries = mock(PriceAlertSettingQueryUseCase::class.java)
    private val service = GrpcPriceAlertSettingService(queries)
    private val observer = RecordingObserver()

    @Test
    @DisplayName("문자열 변화율을 BigDecimal 로 바꿔 수신자를 찾고 UUID 문자열로 돌려준다")
    fun findsReceivers() {
        val receivers = listOf(UUID.randomUUID(), UUID.randomUUID())
        given(queries.findReceiverIds("KRW-BTC", BigDecimal("0.0300"))).willReturn(receivers)

        service.findReceiverIds(request("KRW-BTC", "0.0300"), observer)

        assertThat(observer.values).singleElement()
            .satisfies({ assertThat(it.receiverIdsList).isEqualTo(receivers.map(UUID::toString)) })
        assertThat(observer.completed).isTrue()
    }

    @ParameterizedTest
    @CsvSource(
        "' ', 0.03, market_code must not be blank",
        "KRW-BTC, '', target_change_rate must not be blank",
        "KRW-BTC, abc, target_change_rate is invalid",
    )
    @DisplayName("잘못된 요청은 INVALID_ARGUMENT 하나로 끝내고 조회하지 않는다")
    fun rejectsInvalidRequest(marketCode: String, rate: String, message: String) {
        service.findReceiverIds(request(marketCode, rate), observer)

        val status = Status.fromThrowable(observer.error)
        assertThat(status.code).isEqualTo(Status.Code.INVALID_ARGUMENT)
        assertThat(status.description).isEqualTo(message)
        assertThat(observer.values).isEmpty()
        assertThat(observer.completed).isFalse()
        verifyNoInteractions(queries)
    }

    private fun request(marketCode: String, rate: String): GrpcFindPriceAlertReceiversRequest =
        GrpcFindPriceAlertReceiversRequest.newBuilder().setMarketCode(marketCode).setTargetChangeRate(rate).build()

    private class RecordingObserver : StreamObserver<GrpcFindPriceAlertReceiversResponse> {
        val values = mutableListOf<GrpcFindPriceAlertReceiversResponse>()
        var error: Throwable? = null
        var completed = false

        override fun onNext(value: GrpcFindPriceAlertReceiversResponse) {
            values += value
        }

        override fun onError(error: Throwable) {
            this.error = error
        }

        override fun onCompleted() {
            completed = true
        }
    }
}
