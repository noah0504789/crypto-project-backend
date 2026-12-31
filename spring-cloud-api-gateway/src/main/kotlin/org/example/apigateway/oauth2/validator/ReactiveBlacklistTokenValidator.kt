package org.example.apigateway.oauth2.validator

import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import org.example.apigateway.oauth2.application.service.BlacklistTokenService
import org.springframework.http.HttpStatus
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtValidationException
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import reactor.core.publisher.Mono

@Component
class ReactiveBlacklistTokenValidator(private val blacklistTokenService: BlacklistTokenService) {

    fun validate(token: Jwt): Mono<Jwt> =
        blacklistTokenService.existsByAccessToken(token.tokenValue)
            .onErrorMap({ it is StatusException || it is StatusRuntimeException }) { error ->
                ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Token blacklist lookup unavailable", error)
            }
            .flatMap { blacklisted ->
                if (blacklisted) {
                    Mono.error(JwtValidationException("blacklist token", listOf(BLACKLIST_ERROR)))
                } else {
                    Mono.just(token)
                }
            }

    private companion object {
        private val BLACKLIST_ERROR = OAuth2Error("invalid_token", "blacklist token", null)
    }
}
