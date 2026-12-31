package org.example.apigateway.oauth2.validator

import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import reactor.core.publisher.Mono

class BlacklistAwareReactiveJwtDecoder(
    private val delegate: ReactiveJwtDecoder,
    private val blacklistTokenValidator: ReactiveBlacklistTokenValidator,
) : ReactiveJwtDecoder {

    override fun decode(token: String): Mono<Jwt> = delegate.decode(token).flatMap(blacklistTokenValidator::validate)
}
