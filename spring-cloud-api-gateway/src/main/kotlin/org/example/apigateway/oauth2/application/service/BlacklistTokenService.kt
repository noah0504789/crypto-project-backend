package org.example.apigateway.oauth2.application.service

import org.example.apigateway.oauth2.adapter.out.grpc.GrpcBlacklistTokenClientAdapter
import org.springframework.stereotype.Service
import reactor.core.publisher.Mono

@Service
class BlacklistTokenService(private val blacklistTokenClientAdapter: GrpcBlacklistTokenClientAdapter) {

    fun existsByAccessToken(accessToken: String): Mono<Boolean> = blacklistTokenClientAdapter.existsByAccessToken(accessToken)
}
