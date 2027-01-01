package org.example.websocket.gateway.session.application.out

interface SessionLocationPort {

    fun save(userId: String, sessionId: String, serverId: String)

    fun deleteIfServerMatches(userId: String, sessionId: String, expectedServerId: String)

    fun delete(userId: String, sessionId: String)

    fun refreshTtl(userId: String)
}
