package org.example.upbitconnector.adapter.out.metrics

object UpbitMetricNames {

    const val TICKER_RECEIVED = "upbit.ticker.received"
    const val TICKER_PUBLISHED = "upbit.ticker.published"
    const val TICKER_PUBLISH_FAILED = "upbit.ticker.publish.failed"
    const val TICKER_PUBLISH_LATENCY = "upbit.ticker.publish"
    const val WEBSOCKET_RECONNECT = "upbit.websocket.reconnect"
    const val COLLECT_RESTART = "upbit.collect.restart"

    const val TAG_CODE = "code"
    const val TAG_REASON = "reason"

    const val REASON_ERROR = "error"
    const val REASON_COMPLETED = "completed"
}
