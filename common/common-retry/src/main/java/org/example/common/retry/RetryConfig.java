package org.example.common.retry;

import org.springframework.context.annotation.Configuration;
import org.springframework.retry.annotation.EnableRetry;

/** 서비스 메서드의 {@code @Retryable}·{@code @Recover} 를 켠다. */
@EnableRetry
@Configuration
public class RetryConfig {
}
