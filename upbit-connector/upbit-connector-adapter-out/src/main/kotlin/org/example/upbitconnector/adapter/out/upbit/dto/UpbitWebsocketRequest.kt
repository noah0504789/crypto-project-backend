package org.example.upbitconnector.adapter.out.upbit.dto

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonValue

/** Upbit WebSocket 구독 요청은 객체가 아니라 JSON 배열이다. */
class UpbitWebsocketRequest private constructor(@get:JsonValue val payload: List<Any>) {

    @JvmRecord
    private data class TicketField(val ticket: String)

    @JvmRecord
    private data class TypeField(
        val type: String,
        val codes: List<String>,
        @JsonProperty("is_only_snapshot") val isOnlySnapshot: Boolean,
        @JsonProperty("is_only_realtime") val isOnlyRealtime: Boolean,
    )

    companion object {

        @JvmStatic
        fun ticker(ticket: String, codes: List<String>): UpbitWebsocketRequest = UpbitWebsocketRequest(
            listOf(
                TicketField(ticket),
                TypeField("ticker", codes, isOnlySnapshot = false, isOnlyRealtime = true),
            ),
        )
    }
}
