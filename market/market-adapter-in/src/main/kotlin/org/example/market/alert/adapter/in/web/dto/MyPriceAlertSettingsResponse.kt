package org.example.market.alert.adapter.`in`.web.dto

import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import java.math.BigDecimal

data class MyPriceAlertSettingsResponse(val settings: List<MyPriceAlertSettingResponse>) {

    data class MyPriceAlertSettingResponse(
        val code: String,
        val enabled: Boolean,
        val targetChangeRate: BigDecimal,
    ) {

        companion object {

            fun from(result: MyPriceAlertSettingResult): MyPriceAlertSettingResponse =
                MyPriceAlertSettingResponse(result.code, result.enabled, result.targetChangeRate)
        }
    }

    companion object {

        fun from(results: List<MyPriceAlertSettingResult>): MyPriceAlertSettingsResponse =
            MyPriceAlertSettingsResponse(results.map { MyPriceAlertSettingResponse.from(it) })
    }
}
