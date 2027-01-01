package org.example.market.alert.adapter.`in`.grpc

import io.grpc.Status
import io.grpc.stub.StreamObserver
import net.devh.boot.grpc.server.service.GrpcService
import org.example.grpc.market.GrpcFindPriceAlertReceiversRequest
import org.example.grpc.market.GrpcFindPriceAlertReceiversResponse
import org.example.grpc.market.PriceAlertSettingServiceGrpc
import org.example.market.alert.application.port.`in`.PriceAlertSettingQueryUseCase
import java.math.BigDecimal

@GrpcService
class GrpcPriceAlertSettingService(
    private val priceAlertSettingQueryUseCase: PriceAlertSettingQueryUseCase,
) : PriceAlertSettingServiceGrpc.PriceAlertSettingServiceImplBase() {

    override fun findReceiverIds(
        request: GrpcFindPriceAlertReceiversRequest,
        responseObserver: StreamObserver<GrpcFindPriceAlertReceiversResponse>,
    ) {
        if (request.marketCode.isBlank()) {
            responseObserver.onInvalidArgument("market_code must not be blank")
            return
        }

        if (request.targetChangeRate.isBlank()) {
            responseObserver.onInvalidArgument("target_change_rate must not be blank")
            return
        }

        val targetChangeRate = try {
            BigDecimal(request.targetChangeRate)
        } catch (e: NumberFormatException) {
            responseObserver.onInvalidArgument("target_change_rate is invalid")
            return
        }

        val receiverIds = priceAlertSettingQueryUseCase.findReceiverIds(request.marketCode, targetChangeRate)

        responseObserver.onNext(
            GrpcFindPriceAlertReceiversResponse.newBuilder()
                .addAllReceiverIds(receiverIds.map { it.toString() })
                .build(),
        )
        responseObserver.onCompleted()
    }

    private fun StreamObserver<*>.onInvalidArgument(description: String) {
        onError(Status.INVALID_ARGUMENT.withDescription(description).asRuntimeException())
    }
}
