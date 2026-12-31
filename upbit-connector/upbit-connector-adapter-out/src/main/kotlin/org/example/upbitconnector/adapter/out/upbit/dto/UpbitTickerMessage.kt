package org.example.upbitconnector.adapter.out.upbit.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

/** Upbit WebSocket ticker 응답. Upbit 필드 이름은 이 타입만 안다. */
@JsonIgnoreProperties(ignoreUnknown = true)
@JvmRecord
data class UpbitTickerMessage(
    @JsonProperty("type") val type: String?,
    @JsonProperty("code") val code: String?,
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
