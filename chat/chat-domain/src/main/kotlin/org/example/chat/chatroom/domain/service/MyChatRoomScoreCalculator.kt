package org.example.chat.chatroom.domain.service

object MyChatRoomScoreCalculator {

    /** 안읽은 방을 항상 상단으로 올리는 가중치. Redis active zset score 를 만드는 Lua 도 같은 값을 쓴다. */
    const val UNREAD_PRIORITY_WEIGHT: Long = 100_000_000_000_000L

    @JvmStatic
    fun unread(lastMsgCreatedAt: Long): Long = lastMsgCreatedAt + UNREAD_PRIORITY_WEIGHT

    @JvmStatic
    fun read(lastMsgCreatedAt: Long): Long = lastMsgCreatedAt
}
