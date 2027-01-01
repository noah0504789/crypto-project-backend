package org.example.user.account.adapter.`in`.grpc

import com.google.protobuf.Timestamp
import com.google.protobuf.util.Timestamps
import org.example.grpc.user.GrpcFindByEmailResponse
import org.example.grpc.user.GrpcSignUpOauth2Response
import org.example.grpc.user.GrpcUser
import org.example.user.account.domain.model.User
import org.springframework.stereotype.Component

@Component
class GrpcUserMapper {

    fun toGrpcUser(user: User): GrpcUser = GrpcUser.newBuilder()
        .setId(user.publicId.toString())
        .setSub(user.sub)
        .setNickname(user.nickname)
        .setEmail(user.email)
        .addAllRoles(user.roleNames)
        .setCreatedAt(toProtoTimestamp(user))
        .build()

    fun toFindByEmailResponse(user: User): GrpcFindByEmailResponse =
        GrpcFindByEmailResponse.newBuilder().setUser(toGrpcUser(user)).build()

    fun emptyFindByEmailResponse(): GrpcFindByEmailResponse = GrpcFindByEmailResponse.newBuilder().build()

    fun toSignUpOauth2Response(user: User): GrpcSignUpOauth2Response =
        GrpcSignUpOauth2Response.newBuilder().setUser(toGrpcUser(user)).build()

    private fun toProtoTimestamp(user: User): Timestamp = Timestamps.fromMillis(user.createdAtInstant()!!.toEpochMilli())
}
