package org.example.common.retry;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * 소비 바인딩에 {@code common-error-handler-bean-name: nonSkippingConsumerErrorHandler} 로 붙이는 에러 핸들러.
 * 소비자까지 올라온 실패(사실상 DLQ 기록 실패)를 3초마다 끝없이 재시도한다 — 기록되지 않은 이벤트를 건너뛰지 않기 위해서다.
 */
@Configuration
public class KafkaConsumerErrorHandlerConfig {

    public static final String NON_SKIPPING_CONSUMER_ERROR_HANDLER = "nonSkippingConsumerErrorHandler";

    private static final long RETRY_INTERVAL_MS = 3000L;

    @Bean(NON_SKIPPING_CONSUMER_ERROR_HANDLER)
    public DefaultErrorHandler nonSkippingConsumerErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(RETRY_INTERVAL_MS, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
