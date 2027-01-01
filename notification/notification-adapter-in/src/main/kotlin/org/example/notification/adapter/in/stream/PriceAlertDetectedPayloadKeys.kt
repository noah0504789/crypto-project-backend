package org.example.notification.adapter.`in`.stream

import org.example.common.event.TypedKey

object PriceAlertDetectedPayloadKeys {
    val CODE = key<String>("code")
    val PRICE = key<Double>("price")
    val OCCURRED_AT_MS = key<Long>("occurredAtMs")
    val AVG_INTERVAL = key<Int>("avgInterval")
    val AVG_PRICE = key<Double>("avgPrice")
    val CHANGE_RATE = key<Double>("changeRate")
    val THRESHOLD = key<String>("threshold")

    // 숫자 타입은 값이 객체로 담기므로 기본형(double) 이 아니라 객체 타입(Double) 으로 비교한다.
    private inline fun <reified T : Any> key(name: String): TypedKey<T> = TypedKey(name, T::class.javaObjectType)
}
