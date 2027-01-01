package org.example.websocket.gateway.adapter.`in`.websocket.config

import com.fasterxml.jackson.databind.ObjectMapper
import org.example.common.enums.HttpHeaderKey
import org.example.common.properties.ApiPathProperties
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Configuration
import org.springframework.http.server.ServerHttpRequest
import org.springframework.messaging.converter.DefaultContentTypeResolver
import org.springframework.messaging.converter.MappingJackson2MessageConverter
import org.springframework.messaging.converter.MessageConverter
import org.springframework.messaging.simp.config.ChannelRegistration
import org.springframework.messaging.simp.config.MessageBrokerRegistry
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.util.MimeTypeUtils
import org.springframework.web.socket.WebSocketHandler
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker
import org.springframework.web.socket.config.annotation.StompEndpointRegistry
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer
import org.springframework.web.socket.server.support.DefaultHandshakeHandler
import java.security.Principal

@Configuration
@EnableWebSocketMessageBroker
class StompConfig(
    @Qualifier("stompBrokerExecutor") private val stompBrokerExecutor: ThreadPoolTaskExecutor,
    @Qualifier("stompInboundExecutor") private val stompInboundExecutor: ThreadPoolTaskExecutor,
    @Qualifier("stompOutboundExecutor") private val stompOutboundExecutor: ThreadPoolTaskExecutor,
    private val objectMapper: ObjectMapper,
    private val apiPathProperties: ApiPathProperties,
) : WebSocketMessageBrokerConfigurer {

    override fun configureMessageConverters(messageConverters: MutableList<MessageConverter>): Boolean {
        val resolver = DefaultContentTypeResolver()
        resolver.defaultMimeType = MimeTypeUtils.APPLICATION_JSON

        val converter = MappingJackson2MessageConverter()
        converter.objectMapper = objectMapper
        converter.contentTypeResolver = resolver
        converter.setPrettyPrint(false)

        messageConverters.add(converter)
        return false
    }

    override fun registerStompEndpoints(registry: StompEndpointRegistry) {
//        registry.setPreserveReceiveOrder(true)
        registry.addEndpoint(apiPathProperties.websocket().sockJsEndpoint())
            .setAllowedOriginPatterns("*")
            .setHandshakeHandler(handshakeHandler())
            .withSockJS()

        registry.addEndpoint(apiPathProperties.websocket().nativeEndpoint())
            .setHandshakeHandler(handshakeHandler())
            .setAllowedOriginPatterns("*")
    }

    override fun configureMessageBroker(registry: MessageBrokerRegistry) {
        registry
//            .setPreservePublishOrder(true) // produce 순서 보장
            .setApplicationDestinationPrefixes(apiPathProperties.stomp().applicationDestinationPrefix()) // @MessageMapping
            .setUserDestinationPrefix(apiPathProperties.stomp().userDestinationPrefix())
            .setCacheLimit(1024 * 8)
            .enableSimpleBroker("/topic", "/queue") // produce prefix

        registry.configureBrokerChannel()
            .taskExecutor(stompBrokerExecutor)
    }

    override fun configureClientInboundChannel(registration: ChannelRegistration) {
        registration.taskExecutor(stompInboundExecutor)
    }

    override fun configureClientOutboundChannel(registration: ChannelRegistration) {
        registration.taskExecutor(stompOutboundExecutor)
    }

    private fun handshakeHandler(): DefaultHandshakeHandler = object : DefaultHandshakeHandler() {
        override fun determineUser(
            request: ServerHttpRequest,
            wsHandler: WebSocketHandler,
            attributes: MutableMap<String, Any>,
        ): Principal {
            val userId = request.headers.getFirst(HttpHeaderKey.USER_ID.value())
            if (userId.isNullOrBlank()) {
                throw RuntimeException("Missing ${HttpHeaderKey.USER_ID.value()}")
            }

            return Principal { userId }
        }
    }
}
