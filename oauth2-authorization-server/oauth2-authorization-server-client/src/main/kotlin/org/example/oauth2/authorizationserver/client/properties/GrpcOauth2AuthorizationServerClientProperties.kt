package org.example.oauth2.authorizationserver.client.properties

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/** auth.v1 gRPC 호출 deadline(Access·Refresh·Blacklist·AuthorizedClient 공용). */
@ConfigurationProperties(prefix = "app.grpc.oauth2-authorization-server-client")
data class GrpcOauth2AuthorizationServerClientProperties(val deadline: Duration) {

    fun deadlineMillis(): Long = deadline.toMillis()
}
