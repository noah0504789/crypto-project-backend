package org.example.apigateway.ratelimit

object RateLimitedRouteId {

    const val OAUTH2_AUTHORIZATION = "oauth2-authorization-route"
    const val OAUTH2_CALLBACK = "oauth2-callback-route"
    const val TOKEN_REFRESH = "token-refresh-route"
    const val LOGOUT = "logout-route"
    const val USER_SIGN_UP = "user-sign-up-route"
    const val USER_COMMAND = "user-command-route"
    const val USER_QUERY = "user-query-route"
    const val WEBSOCKET_NATIVE_HANDSHAKE = "ws-native-upgrade"
    const val WEBSOCKET_HANDSHAKE = "ws-upgrade"
    const val CHAT_COMMAND = "chat-command-route"
    const val CHAT_QUERY = "chat-query-route"
    const val CHAT_PUBLIC_QUERY = "chat-public-query-route"
    const val MARKET_COMMAND = "market-command-route"
    const val MARKET_QUERY = "market-query-route"
    const val MARKET_PUBLIC_QUERY = "market-public-query-route"
    const val NOTIFICATION_COMMAND = "notification-command-route"
    const val NOTIFICATION_QUERY = "notification-query-route"
}
