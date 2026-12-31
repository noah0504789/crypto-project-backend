package org.example.upbitconnector.application.port.out

/**
 * 수집 파이프라인 관측 지표. application 이 Micrometer 를 모르도록 포트로 둔다.
 */
interface UpbitTickerMetricsPort {

    fun tickerReceived(code: String)

    fun tickerPublished(code: String, elapsedNanos: Long)

    fun tickerPublishFailed(code: String)
}
