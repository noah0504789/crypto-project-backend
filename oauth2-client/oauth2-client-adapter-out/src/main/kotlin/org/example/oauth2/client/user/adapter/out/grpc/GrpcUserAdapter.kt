package org.example.oauth2.client.user.adapter.out.grpc

import com.google.protobuf.Timestamp
import org.example.common.grpc.client.GrpcFutures
import org.example.common.time.ServiceTimeConverter
import org.example.grpc.user.GrpcUser
import org.example.oauth2.client.user.application.service.result.UserAccountResult
import org.example.oauth2.client.user.port.out.UserPort
import org.example.user.client.UserClient
import org.springframework.stereotype.Service
import java.time.Instant
import java.time.LocalDateTime
import java.util.Optional

@Service
class GrpcUserAdapter(private val userClient: UserClient) : UserPort {

    override fun findByEmail(email: String): Optional<UserAccountResult> {
        val response = GrpcFutures.join(userClient.findByEmail(email))

        return if (response.hasUser()) Optional.of(response.user.toResult()) else Optional.empty()
    }

    override fun signUpOauth2(sub: String, email: String, nickname: String): UserAccountResult =
        GrpcFutures.join(userClient.signUpOauth2(sub, email, nickname)).user.toResult()

    private fun GrpcUser.toResult(): UserAccountResult = UserAccountResult(
        id = id,
        sub = sub,
        nickname = nickname,
        email = email,
        roles = rolesList,
        createdAt = if (hasCreatedAt()) createdAt.toLocalDateTime() else null,
    )

    private fun Timestamp.toLocalDateTime(): LocalDateTime =
        ServiceTimeConverter.toLocalDateTime(Instant.ofEpochSecond(seconds, nanos.toLong()))
}
