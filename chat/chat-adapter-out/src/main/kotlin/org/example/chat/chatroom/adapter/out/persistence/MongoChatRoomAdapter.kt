package org.example.chat.chatroom.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessage
import org.example.chat.chatmessage.adapter.out.persistence.MongoChatMessageRepository
import org.example.chat.chatroom.application.exception.ChatRoomNotFoundException
import org.example.chat.chatroom.application.exception.DuplicateChatRoomTitleException
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort
import org.example.chat.chatroom.application.service.result.ChatRoomLeaveResult
import org.example.chat.chatroom.application.service.result.ChatRoomMemberReadState
import org.example.chat.chatroom.application.service.result.MyChatRoomState
import org.example.chat.chatroom.domain.exception.ChatRoomMembershipNotFoundException
import org.example.chat.chatroom.domain.model.ChatRoom
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.chat.exception.ChatPersistenceException
import org.example.chat.infra.exception.MongoChatPersistenceExceptionTranslator
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.Optional

@Repository
class MongoChatRoomAdapter(
    private val chatRoomRepository: MongoChatRoomRepository,
    private val membershipRepository: MongoChatRoomMembershipRepository,
    private val chatMessageRepository: MongoChatMessageRepository,
) : ChatRoomPersistencePort {

    override fun findById(id: String): Optional<ChatRoom> =
        chatRoomRepository.findByIdAndDeletedFalse(ObjectId(id)).map { it.toDomain() }

    override fun findByIdWithLatestMessage(id: String): Optional<ChatRoom> {
        val roomId = ObjectId(id)

        return chatRoomRepository.findByIdAndDeletedFalseFromPrimary(roomId)
            .map { withLatest(it, chatMessageRepository.findLatestByRoomIdFromPrimary(roomId).orElse(null)) }
    }

    override fun listByIdsWithLatestMessage(ids: List<String>): List<ChatRoom> {
        if (ids.isEmpty()) {
            return emptyList()
        }

        return attachLatestMessagesFromPrimary(chatRoomRepository.listByIdsAndDeletedFalse(ids.map { ObjectId(it) }))
    }

    override fun listPopularRooms(category: ChatRoomCategory, limit: Int): List<ChatRoom> =
        attachLatestMessagesFromPrimary(chatRoomRepository.listPopularRooms(category, 0, limit))

    override fun listPopularRoomsAfter(
        category: ChatRoomCategory,
        lastRoomId: String,
        lastPopularity: Long,
        limit: Int,
    ): List<ChatRoom> {
        val rooms = chatRoomRepository.listPopularRoomsAfter(category, lastRoomId, lastPopularity, limit)

        return attachLatestMessages(rooms) { chatMessageRepository.listLatestMessagesByRoomIdsFromSecondary(it) }
    }

    override fun listRoomsForPopularityRecompute(category: ChatRoomCategory): List<ChatRoom> =
        chatRoomRepository.listAllByCategory(category).map { it.toDomain() }

    override fun updatePopularities(roomIdToPopularity: Map<String, Long>) {
        chatRoomRepository.bulkUpdatePopularity(roomIdToPopularity)
    }

    override fun listMyRoomStates(memberId: String): List<MyChatRoomState> {
        val memberships = membershipRepository.listMemberships(memberId)
        if (memberships.isEmpty()) {
            return emptyList()
        }

        val lastReadSeqByRoomId = memberships.associate { it.roomId.toHexString() to (it.lastMsgReadSeq ?: 0L) }
        val rooms = chatRoomRepository.listByIdsAndDeletedFalse(memberships.map { it.roomId })

        return attachLatestMessagesFromPrimary(rooms)
            .map { MyChatRoomState(it, lastReadSeqByRoomId.getValue(it.id!!)) }
    }

    override fun existsByTitle(title: String): Boolean = chatRoomRepository.existsByTitleAndDeletedFalse(title)

    override fun getLastReadSeq(id: String?, memberId: String): Long? =
        membershipRepository.findById(MongoChatRoomMembership.generateId(id, memberId))
            .orElseThrow { ChatRoomMembershipNotFoundException(id, memberId) }
            .lastMsgReadSeq

    override fun listMemberReadStates(id: String): List<ChatRoomMemberReadState> =
        membershipRepository.findAllByRoomId(ObjectId(id))
            .map { ChatRoomMemberReadState(it.memberId, it.lastMsgReadSeq ?: 0L) }

    override fun create(chatRoom: ChatRoom): ChatRoom {
        writeRoom("failed to create chat room. roomId=${chatRoom.id}") {
            chatRoomRepository.save(MongoChatRoom.fromDomain(chatRoom))
            membershipRepository.advanceLastReadSeq(chatRoom.id!!, chatRoom.hostId!!, 0L)
        }

        return chatRoom
    }

    override fun updateRoomAndReturn(id: String, updates: Map<String, Any>): ChatRoom =
        writeRoom("failed to update chat room. roomId=$id") {
            chatRoomRepository.updateRoomAndReturn(ObjectId(id), updates)
                .map { it.toDomain() }
                .orElseThrow { ChatRoomNotFoundException(id) }
        }

    override fun updateMessageState(id: String, count: Int, lastMessageCreatedAtMs: Long): Long =
        chatRoomRepository.updateMessageState(ObjectId(id), count, Instant.ofEpochMilli(lastMessageCreatedAtMs))
            .map { it.lastMsgSeq!! }
            .orElseThrow { ChatRoomNotFoundException(id) }

    override fun decrementMessageCount(id: String) {
        chatRoomRepository.incrementRoomField(ObjectId(id), "msgCnt", -1)
    }

    override fun activateMembership(id: String, memberId: String, lastMsgReadSeq: Long?) {
        membershipRepository.advanceLastReadSeq(id, memberId, lastMsgReadSeq)
    }

    override fun joinMembership(id: String, memberId: String): Boolean =
        write("failed to join chat room. roomId=$id, memberId=$memberId") {
            chatRoomRepository.addMemberToOpenRoom(ObjectId(id), memberId)
        }

    override fun deleteMembership(id: String, memberId: String) {
        write("failed to delete chat room membership. roomId=$id, memberId=$memberId") {
            membershipRepository.deleteByRoomIdAndMemberId(ObjectId(id), memberId)
        }
    }

    override fun leave(id: String, memberId: String): Optional<ChatRoomLeaveResult> =
        write("failed to leave chat room. roomId=$id, memberId=$memberId") {
            chatRoomRepository.removeMemberAndCloseIfEmpty(ObjectId(id), memberId).map {
                ChatRoomLeaveResult(it.deleted, it.category!!, it.title, it.memberIds.orEmpty() + memberId)
            }
        }

    override fun close(id: String): Boolean =
        write("failed to close chat room. roomId=$id") { chatRoomRepository.close(ObjectId(id)) }

    override fun findRoomIdsPendingCleanup(limit: Int): List<String> =
        chatRoomRepository.findIdsPendingCleanup(limit).map { it.toHexString() }

    override fun cleanupClosedRoom(id: String) {
        write("failed to clean up closed chat room. roomId=$id") {
            val roomId = ObjectId(id)
            chatMessageRepository.softDeleteByRoomId(roomId)
            membershipRepository.deleteByRoomId(roomId)
            chatRoomRepository.clearCleanupPending(roomId)
        }
    }

    private fun <T> writeRoom(message: String, work: () -> T): T =
        try {
            write(message, work)
        } catch (e: ChatPersistenceException) {
            if (MongoChatPersistenceExceptionTranslator.isDuplicateKey(e)) {
                throw DuplicateChatRoomTitleException(e)
            }
            throw e
        }

    /** 요청 안에서 바로 쓰므로 실패를 영속성 예외로 번역해 일시 장애를 구분한다. 방이 없는 경우는 그대로 올린다. */
    private fun <T> write(message: String, work: () -> T): T =
        try {
            work()
        } catch (e: ChatRoomNotFoundException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: RuntimeException) {
            throw MongoChatPersistenceExceptionTranslator.translate(message, e)
        }

    private fun attachLatestMessagesFromPrimary(rooms: List<MongoChatRoom>): List<ChatRoom> =
        attachLatestMessages(rooms) { chatMessageRepository.listLatestMessagesByRoomIds(it) }

    private fun attachLatestMessages(
        rooms: List<MongoChatRoom>,
        findLatestMessages: (List<ObjectId>) -> List<MongoChatMessage>,
    ): List<ChatRoom> {
        if (rooms.isEmpty()) {
            return emptyList()
        }

        val latestByRoomId = findLatestMessages(rooms.map { it.id!! }).associateBy { it.roomId }

        return rooms.map { withLatest(it, latestByRoomId[it.id]) }
    }

    private fun withLatest(room: MongoChatRoom, latest: MongoChatMessage?): ChatRoom =
        if (latest == null) {
            room.toDomainWithNoLatestMessage()
        } else {
            room.toDomainWithLatest(latest.id!!.toHexString(), latest.content, latest.createdAt)
        }
}
