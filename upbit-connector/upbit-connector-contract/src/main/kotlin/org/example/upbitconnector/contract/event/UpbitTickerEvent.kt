package org.example.upbitconnector.contract.event

import com.fasterxml.jackson.annotation.JsonProperty

/**
 * `upbit-ticker-event` 계약. JSON 이름은 처음 Upbit 응답에서 가져왔지만 Upbit 응답과는 별개다. Upbit 응답은 adapter-out의
 * `UpbitTickerMessage`가 받아 변환한다. 소비자(market-detection Kafka Streams)와 공유하므로 JSON 프로퍼티 이름을 바꾸지 않는다.
 */
@JvmRecord
data class UpbitTickerEvent(
    @JsonProperty("type") val type: String?,
    @JsonProperty("code") val code: String,
    @JsonProperty("opening_price") val openingPrice: Double?,
    @JsonProperty("high_price") val highPrice: Double?,
    @JsonProperty("low_price") val lowPrice: Double?,
    @JsonProperty("trade_price") val tradePrice: Double?,
    @JsonProperty("prev_closing_price") val prevClosingPrice: Double?,
    @JsonProperty("change") val change: String?,
    @JsonProperty("change_price") val changePrice: Double?,
    @JsonProperty("signed_change_price") val signedChangePrice: Double?,
    @JsonProperty("change_rate") val changeRate: Double?,
    @JsonProperty("signed_change_rate") val signedChangeRate: Double?,
    @JsonProperty("trade_volume") val tradeVolume: Double?,
    @JsonProperty("acc_trade_volume") val accTradeVolume: Double?,
    @JsonProperty("acc_trade_volume_24h") val accTradeVolume24h: Double?,
    @JsonProperty("acc_trade_price") val accTradePrice: Double?,
    @JsonProperty("acc_trade_price_24h") val accTradePrice24h: Double?,
    @JsonProperty("trade_date") val tradeDate: String?,
    @JsonProperty("trade_time") val tradeTime: String?,
    @JsonProperty("trade_timestamp") val tradeTimestamp: Long?,
    @JsonProperty("ask_bid") val askBid: String?,
    @JsonProperty("acc_ask_volume") val accAskVolume: Double?,
    @JsonProperty("acc_bid_volume") val accBidVolume: Double?,
    @JsonProperty("highest_52_week_price") val highest52WeekPrice: Double?,
    @JsonProperty("highest_52_week_date") val highest52WeekDate: String?,
    @JsonProperty("lowest_52_week_price") val lowest52WeekPrice: Double?,
    @JsonProperty("lowest_52_week_date") val lowest52WeekDate: String?,
    @JsonProperty("trade_status") val tradeStatus: String?,
    @JsonProperty("market_state") val marketState: String?,
    @JsonProperty("market_state_for_ios") val marketStateForIos: String?,
    @JsonProperty("is_trading_suspended") val isTradingSuspended: Boolean?,
    @JsonProperty("delisting_date") val delistingDate: String?,
    @JsonProperty("market_warning") val marketWarning: String?,
    @JsonProperty("timestamp") val timestamp: Long?,
    @JsonProperty("stream_type") val streamType: String?,
)
