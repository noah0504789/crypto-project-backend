package org.example.oauth2.authorizationserver.user.adapter.out.grpc

import org.example.common.grpc.client.GrpcFutures
import org.example.grpc.user.GrpcUser
import org.example.oauth2.authorizationserver.user.application.port.out.UserQueryPort
import org.example.oauth2.authorizationserver.user.application.service.result.UserAuthorityResult
import org.example.user.client.UserClient
import org.springframework.stereotype.Service
import java.util.Optional

@Service
class GrpcUserQueryAdapter(private val userClient: UserClient) : UserQueryPort {

    override fun findByEmail(email: String): Optional<UserAuthorityResult> {
        val response = GrpcFutures.join(userClient.findByEmail(email))

        return if (response.hasUser()) Optional.of(response.user.toResult()) else Optional.empty()
    }

    private fun GrpcUser.toResult() = UserAuthorityResult(id, rolesList)
}
