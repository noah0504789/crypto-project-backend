package org.example.chat

import org.assertj.core.api.Assertions.assertThat
import org.example.chat.cache.application.port.out.CacheRepairPort
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort
import org.example.chat.chatmessage.application.service.ChatMessageQueryRepairService
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery
import org.example.chat.chatroom.application.port.`in`.PopularChatRoomRefreshUseCase
import org.example.chat.chatroom.application.port.out.ChatRoomCachePort
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.chatroom.application.properties.MyChatRoomProperties
import org.example.chat.chatroom.application.properties.PopularChatRoomProperties
import org.example.chat.chatroom.application.service.ChatRoomQueryRepairService
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import java.time.LocalDateTime
import java.util.function.Supplier

/** 옛 서버와 새 서버가 같은 키로 잠가야 해서 repair 키 문자열을 고정한다. */
class ChatCacheRepairKeyUnitTest {

    private val keys = mutableListOf<String>()
    private val cacheRepair = object : CacheRepairPort {
        @Suppress("UNCHECKED_CAST")
        override fun <T> repair(key: String, recheckAndLoad: Supplier<T>): T {
            keys += key
            val room: Any = ChatRoom.rehydrate("r-1", ChatRoomCategory.FREE, LocalDateTime.MIN)
            return (if (key.startsWith("chatroom:findById")) room else listOf<Any>()) as T
        }
    }

    @Test
    @DisplayName("방 repair 키")
    fun roomKeys() {
        val sut = ChatRoomQueryRepairService(
            mock(ChatRoomCachePort::class.java), mock(ChatRoomPersistencePort::class.java), MyChatRoomProperties(300),
            cacheRepair, mock(PopularChatRoomRefreshUseCase::class.java), PopularChatRoomProperties(100),
        )

        sut.repairRoom("r-1")
        sut.repairPopularRooms(ChatRoomCategory.FREE, 11)
        sut.repairPopularRoomsAfter(ListPopularChatRoomsQuery.nextPage(ChatRoomCategory.STUDY, "r-9", 7L, 11))
        sut.repairMyRooms("u-1", 11)
        sut.repairMyRoomsBefore(ListMyChatRoomsQuery.nextPage("u-1", "r-9", true, 7L, 11), 77L)

        assertThat(keys).containsExactly(
            "chatroom:findById:r-1",
            "chatroom:listMostPopular:FREE:11",
            "chatroom:listNextPopular:STUDY:r-9:7:11",
            "chatroom:listLatestActive:u-1:11",
            "chatroom:listActiveBefore:u-1:r-9:77:11",
        )
    }

    @Test
    @DisplayName("메시지 repair 키")
    fun messageKeys() {
        val sut = ChatMessageQueryRepairService(
            mock(ChatMessageCachePort::class.java), mock(ChatMessagePersistencePort::class.java), cacheRepair,
        )

        sut.repairLatest("r-1", 21)
        sut.repairPrev(ListChatMessagesQuery.prevPage("r-1", "u-1", "m-9", null, 21))

        assertThat(keys).containsExactly("chatmessage:listLatest:r-1:21", "chatmessage:listPrev:r-1:m-9:0:21")
    }
}
