package org.example.chat.chatroom.application.port.out

import org.example.chat.chatroom.application.service.result.ChatRoomLeaveResult
import org.example.chat.chatroom.application.service.result.ChatRoomMemberReadState
import org.example.chat.chatroom.application.service.result.MyChatRoomState
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import java.util.Optional

interface ChatRoomPersistencePort {

    fun findById(id: String): Optional<ChatRoom>

    fun findByIdWithLatestMessage(id: String): Optional<ChatRoom>

    fun listByIdsWithLatestMessage(ids: List<String>): List<ChatRoom>

    fun listPopularRooms(category: ChatRoomCategory, limit: Int): List<ChatRoom>

    fun listPopularRoomsAfter(
        category: ChatRoomCategory,
        lastRoomId: String,
        lastPopularity: Long,
        limit: Int,
    ): List<ChatRoom>

    fun listRoomsForPopularityRecompute(category: ChatRoomCategory): List<ChatRoom>

    fun updatePopularities(roomIdToPopularity: Map<String, Long>)

    /**
     * 내 방 목록 projection 을 다시 만들 때 쓰는 durable source. 사용자의 membership 전체와 방을
     * 함께 읽어 오며 정렬은 하지 않는다 — 정렬 점수 계산과 복구 상한 적용은 application 이
     * 담당한다(→ `MyChatRoomScoreCalculator`).
     */
    fun listMyRoomStates(memberId: String): List<MyChatRoomState>

    fun getLastReadSeq(id: String?, memberId: String): Long?

    fun listMemberReadStates(id: String): List<ChatRoomMemberReadState>

    fun existsByTitle(title: String): Boolean

    /** 방과 방장 멤버십 초기 상태를 저장한다. 방장 읽음 위치는 더 큰 값을 되돌리지 않는다. 두 쓰기를 한 트랜잭션으로 묶는 것은 호출자 몫이다. */
    fun create(chatRoom: ChatRoom): ChatRoom

    fun updateRoomAndReturn(id: String, updates: Map<String, @JvmSuppressWildcards Any>): ChatRoom

    fun updateMessageState(id: String, count: Int, lastMessageCreatedAtMs: Long): Long

    fun decrementMessageCount(id: String)

    fun activateMembership(id: String, memberId: String, lastMsgReadSeq: Long?)

    /** 열린 방에만 참여시킨다. 방이 없거나 이미 닫혔으면 false. */
    fun joinMembership(id: String, memberId: String): Boolean

    /** 요청자의 멤버십(읽음 위치)만 지운다. */
    fun deleteMembership(id: String, memberId: String)

    /**
     * 열려 있고 요청자가 참여 중인 방에서 요청자를 빼고, 남은 참여자가 없으면 같은 원자 연산에서 방을 닫는다.
     * 조건에 맞는 방이 없으면(중복 퇴장·이미 닫힘·없는 방) empty.
     */
    fun leave(id: String, memberId: String): Optional<ChatRoomLeaveResult>

    /** 열린 방을 닫는다(deleted=true, cleanupPending=true). 이미 닫혔으면 false. 메시지·멤버십 정리는 스케줄러가 한다. */
    fun close(id: String): Boolean

    /** 닫혔지만 메시지·멤버십 정리가 남은 방(cleanupPending=true) ID 를 오래된 순으로 돌려준다. */
    fun findRoomIdsPendingCleanup(limit: Int): List<String>

    /** 닫힌 방의 메시지를 soft delete 하고 멤버십을 지운 뒤 cleanupPending 을 해제한다. 여러 번 실행해도 결과가 같다. */
    fun cleanupClosedRoom(id: String)
}
