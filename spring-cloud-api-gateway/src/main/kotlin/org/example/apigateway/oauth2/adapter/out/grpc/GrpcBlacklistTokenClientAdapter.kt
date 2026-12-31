package org.example.apigateway.oauth2.adapter.out.grpc

import org.example.oauth2.authorizationserver.client.Oauth2AuthorizationServerClient
import org.springframework.stereotype.Service
import reactor.core.publisher.Mono

@Service
class GrpcBlacklistTokenClientAdapter(private val authorizationServerClient: Oauth2AuthorizationServerClient) {

    fun existsByAccessToken(accessToken: String): Mono<Boolean> =
        Mono.defer { Mono.fromFuture(authorizationServerClient.existsBlacklist(accessToken)) }
            .map { it.value }
}
