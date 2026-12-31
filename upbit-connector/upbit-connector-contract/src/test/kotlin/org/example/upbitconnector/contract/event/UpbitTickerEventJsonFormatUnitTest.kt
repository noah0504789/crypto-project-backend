package org.example.upbitconnector.contract.event

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class UpbitTickerEventJsonFormatUnitTest {

    private val mapper = ObjectMapper()

    @Test
    @DisplayName("upbit-ticker-event 의 JSON 필드 이름과 값을 읽고 쓸 때 모두 유지한다")
    fun keepsKafkaJsonFields() {
        val event = mapper.readValue(FULL_JSON, UpbitTickerEvent::class.java)

        assertThat(mapper.readTree(mapper.writeValueAsString(event))).isEqualTo(mapper.readTree(FULL_JSON))
    }

    @Test
    @DisplayName("종목 코드만 있는 메시지는 나머지를 null 로 읽는다")
    fun readsMissingFieldsAsNull() {
        val event = mapper.readValue("""{"code":"KRW-BTC"}""", UpbitTickerEvent::class.java)

        assertThat(event.code).isEqualTo("KRW-BTC")
        assertThat(listOf(event.tradePrice, event.tradeTimestamp, event.isTradingSuspended)).containsOnlyNulls()
    }

    private companion object {
        val FULL_JSON = """
            {"type":"ticker","code":"KRW-BTC","opening_price":3.5,"high_price":4.5,"low_price":5.5,"trade_price":6.5,
             "prev_closing_price":7.5,"change":"RISE","change_price":9.5,"signed_change_price":10.5,"change_rate":11.5,
             "signed_change_rate":12.5,"trade_volume":13.5,"acc_trade_volume":14.5,"acc_trade_volume_24h":15.5,
             "acc_trade_price":16.5,"acc_trade_price_24h":17.5,"trade_date":"20260101","trade_time":"010203",
             "trade_timestamp":1020,"ask_bid":"ASK","acc_ask_volume":22.5,"acc_bid_volume":23.5,
             "highest_52_week_price":24.5,"highest_52_week_date":"2026-01-02","lowest_52_week_price":26.5,
             "lowest_52_week_date":"2026-01-03","trade_status":"status","market_state":"ACTIVE",
             "market_state_for_ios":"ios","is_trading_suspended":true,"delisting_date":"2026-01-04",
             "market_warning":"NONE","timestamp":1034,"stream_type":"REALTIME"}
        """
    }
}
