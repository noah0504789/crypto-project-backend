package org.example.market.alert.adapter.`in`.web

import jakarta.validation.Valid
import org.example.common.enums.HttpHeaderKey.USER_ID_VALUE
import org.example.market.alert.adapter.`in`.web.dto.MyPriceAlertSettingsResponse
import org.example.market.alert.adapter.`in`.web.dto.PriceAlertSettingChangeRequest
import org.example.market.alert.application.port.`in`.PriceAlertSettingCommandUseCase
import org.example.market.alert.application.port.`in`.PriceAlertSettingQueryUseCase
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
class PriceAlertSettingController(
    private val priceAlertSettingQueryUseCase: PriceAlertSettingQueryUseCase,
    private val priceAlertSettingCommandUseCase: PriceAlertSettingCommandUseCase,
) {

    @GetMapping("\${api-path.market.price-alerts-me}")
    fun getMySettings(@RequestHeader(USER_ID_VALUE) userPublicId: UUID): ResponseEntity<MyPriceAlertSettingsResponse> {
        val results = priceAlertSettingQueryUseCase.getMySettings(userPublicId)

        return ResponseEntity.ok(MyPriceAlertSettingsResponse.from(results))
    }

    @PutMapping("\${api-path.market.price-alerts-me}")
    fun changeMySettings(
        @RequestHeader(USER_ID_VALUE) userPublicId: UUID,
        @RequestBody @Valid request: PriceAlertSettingChangeRequest,
    ): ResponseEntity<Void> {
        priceAlertSettingCommandUseCase.changeMySettings(userPublicId, request.toCommand())

        return ResponseEntity.noContent().build()
    }
}
