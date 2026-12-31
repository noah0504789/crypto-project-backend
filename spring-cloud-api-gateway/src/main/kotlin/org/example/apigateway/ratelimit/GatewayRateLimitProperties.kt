package org.example.apigateway.ratelimit

import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Positive
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

// 코틀린 Spring 플러그인이 이 클래스를 open 으로 바꾸면 record 로 만들 수 없어 final 을 직접 적는다.
@Validated
@ConfigurationProperties(prefix = "gateway.rate-limit")
@JvmRecord
final data class GatewayRateLimitProperties(
    @field:Valid val signUp: Bucket,
    @field:Valid val oauth2Authorization: Bucket,
    @field:Valid val oauth2Callback: Bucket,
    @field:Valid val tokenRefresh: Bucket,
    @field:Valid val logout: Bucket,
    @field:Valid val websocketHandshake: Bucket,
    @field:Valid val command: Bucket,
    @field:Valid val query: Bucket,
    @field:Valid val publicQuery: Bucket,
) {

    @JvmRecord
    data class Bucket(
        @field:Positive val replenishRate: Int,
        @field:Positive val burstCapacity: Int,
        @field:Positive val requestedTokens: Int,
    ) {

        @AssertTrue(message = "burstCapacity must be greater than or equal to requestedTokens")
        fun isBurstCapacityValid(): Boolean = burstCapacity >= requestedTokens
    }
}
