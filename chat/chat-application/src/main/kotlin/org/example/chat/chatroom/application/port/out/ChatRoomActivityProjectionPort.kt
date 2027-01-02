package org.example.chat.chatroom.application.port.out

import org.example.chat.chatroom.application.service.result.ChatRoomActivityClaim
import org.example.chat.chatroom.application.service.result.ChatRoomActivityProjectionResult
import org.example.chat.chatroom.application.service.result.ChatRoomMemberActivity

/**
 * 내 방 정렬 projection(Redis active-room ZSET)을 유지하는 아웃바운드 포트.
 *
 * 계층은 셋으로 나뉜다.
 * - durable source of truth: Mongo `chat_room.lastMsgSeq` + `chat_room_membership.lastMsgReadSeq`
 * - 실시간 projector 입력: Redis `last_read` hash
 * - 조회용 결과: Redis active-room ZSET — 언제든 위 둘로 재생성 가능한 projection 이다
 *
 * dirty 인덱스는 내구성 큐가 아니라 "처리할 방을 모아 두는 coalescing 작업 목록"이다.
 * 유실될 수 있으므로 재생성 경로가 항상 함께 있어야 한다.
 */
interface ChatRoomActivityProjectionPort {

    fun claimDirtyRooms(batchSize: Int, nowMs: Long): List<ChatRoomActivityClaim>

    fun project(roomId: String, claimedActivityMs: Long): ChatRoomActivityProjectionResult

    fun reclaimStalledRooms(staleBeforeMs: Long, batchSize: Int, nowMs: Long): List<String>

    fun rebuild(roomId: String, memberActivities: List<ChatRoomMemberActivity>)

    fun requeueDirty(roomId: String, activityMs: Long)

    fun discard(roomId: String)

    fun countDirtyRooms(): Long
}
