package org.example.market.alert.application.service.result

import java.math.BigDecimal

data class MyPriceAlertSettingResult(
    val code: String,
    val enabled: Boolean,
    val targetChangeRate: BigDecimal,
)
