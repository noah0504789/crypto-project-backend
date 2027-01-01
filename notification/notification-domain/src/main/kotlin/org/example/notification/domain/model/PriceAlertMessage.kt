package org.example.notification.domain.model

import org.example.notification.domain.model.NotificationMessagePart.Companion.bold
import org.example.notification.domain.model.NotificationMessagePart.Companion.plain
import kotlin.math.abs

class PriceAlertMessage private constructor(
    @get:JvmName("messageParts") val messageParts: List<NotificationMessagePart>,
) {

    fun title(): String = TITLE

    fun message(): String = messageParts.joinToString("") { it.text }

    companion object {

        private const val TITLE = "가격 알림"

        @JvmStatic
        fun create(
            marketCode: String?,
            price: Double,
            averagePrice: Double,
            averageInterval: Int,
            changeRate: Double?,
        ): PriceAlertMessage {
            val changeRatePercent = (changeRate ?: 0.0) * 100
            val directionText = if (changeRatePercent >= 0) "상승" else "하락"

            return PriceAlertMessage(
                listOf(
                    bold("$marketCode"),
                    plain(" 현재가 "),
                    bold("%,.0f원".format(price)),
                    plain(", 최근 ${averageInterval}분간 평균가 "),
                    bold("%,.0f원".format(averagePrice)),
                    plain(" 대비 "),
                    bold("%.1f%%".format(abs(changeRatePercent))),
                    plain(" "),
                    bold(directionText),
                    plain("했습니다."),
                ),
            )
        }
    }
}
