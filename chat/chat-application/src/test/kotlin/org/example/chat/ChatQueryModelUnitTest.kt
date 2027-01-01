package org.example.chat

import org.assertj.core.api.Assertions.assertThat
import org.example.chat.chatmessage.application.service.query.ListChatMessagesQuery
import org.example.chat.chatroom.application.service.command.ChatRoomUpdateCommand
import org.example.chat.chatroom.application.service.query.ListMyChatRoomsQuery
import org.example.chat.chatroom.application.service.query.ListPopularChatRoomsQuery
import org.example.chat.chatroom.application.service.result.ChatRoomCacheLookupResult
import org.example.chat.chatroom.application.service.result.MyChatRoomSummary
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class ChatQueryModelUnitTest {

    @Test
    @DisplayName("커서 ID 가 없거나 공백이면 첫 페이지다")
    fun detectsFirstPage() {
        assertThat(ListChatMessagesQuery.firstPage("r-1", "u-1", 10).hasNoCursor()).isTrue()
        assertThat(ListChatMessagesQuery.prevPage("r-1", "u-1", " ", 1L, 10).hasNoCursor()).isTrue()
        assertThat(ListChatMessagesQuery.prevPage("r-1", "u-1", "m-1", 7L, 10).hasNoCursor()).isFalse()
        assertThat(ListChatMessagesQuery.prevPage("r-1", "u-1", "m-1", 7L, 10).cursorCreatedAtMs()).isEqualTo(7)
        assertThat(ListChatMessagesQuery.prevPage("r-1", "u-1", "m-1", null, 10).cursorCreatedAtMs()).isZero()
        assertThat(ListMyChatRoomsQuery.firstPage("u-1", 10).hasNoCursor()).isTrue()
        assertThat(ListMyChatRoomsQuery.nextPage("u-1", "", true, 1L, 10).hasNoCursor()).isTrue()
        assertThat(ListPopularChatRoomsQuery.firstPage(ChatRoomCategory.FREE, 10).hasNoCursor()).isTrue()
        assertThat(ListPopularChatRoomsQuery.nextPage(ChatRoomCategory.FREE, "r-1", 1L, 10).hasNoCursor()).isFalse()
    }

    @Test
    @DisplayName("방 수정은 보낸 값만 수정 대상에 넣는다")
    fun collectsUpdatedFields() {
        fun update(title: String?, description: String?, category: ChatRoomCategory?) =
            ChatRoomUpdateCommand("r-1", "u-1", title, description, category).toPayload().toUpdateMap()

        assertThat(update(null, null, null)).isEmpty()
        assertThat(update("제목", "설명", ChatRoomCategory.STUDY)).isEqualTo(
            mapOf("title" to "제목", "description" to "설명", "category" to ChatRoomCategory.STUDY),
        )
    }

    @Test
    @DisplayName("안읽은 수는 방의 마지막 순번에서 읽은 순번을 빼고 0 아래로 내려가지 않는다")
    fun countsUnread() {
        val room = ChatRoom.rehydrate(
            "r-1", "u-1", "제목", "설명", ChatRoomCategory.FREE, setOf("u-1", "u-2"), 3L, 10L, LocalDateTime.MIN,
        )

        assertThat(MyChatRoomSummary.fromRoom(room, null).unreadMsgCnt).isEqualTo(10)
        assertThat(MyChatRoomSummary.fromRoom(room, 7L).unreadMsgCnt).isEqualTo(3)
        assertThat(MyChatRoomSummary.fromRoom(room, 11L).unreadMsgCnt).isZero()
        assertThat(MyChatRoomSummary.fromRoom(room, 7L).memberCnt).isEqualTo(2)
    }

    @Test
    @DisplayName("캐시 조회 결과를 목록 없음·모두 있음·일부 없음으로 나눈다")
    fun classifiesLookup() {
        val room = ChatRoom.rehydrate("r-1", ChatRoomCategory.FREE, LocalDateTime.MIN)
        val none = ChatRoomCacheLookupResult(listOf(), listOf(), listOf())
        val all = ChatRoomCacheLookupResult(listOf("r-1"), listOf(room), listOf())
        val partial = ChatRoomCacheLookupResult(listOf("r-1", "r-2"), listOf(room), listOf("r-2"))

        assertThat(listOf(none, all, partial).map { it.hasNoIndex() }).containsExactly(true, false, false)
        assertThat(listOf(none, all, partial).map { it.isAllHit() }).containsExactly(false, true, false)
    }
}
